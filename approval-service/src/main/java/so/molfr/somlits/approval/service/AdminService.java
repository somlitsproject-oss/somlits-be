package so.molfr.somlits.approval.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.approval.client.StaffDirectory;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.model.Coverage;
import so.molfr.somlits.approval.model.Holiday;
import so.molfr.somlits.approval.model.HolidayYear;
import so.molfr.somlits.approval.model.Reassignment;
import so.molfr.somlits.approval.model.Route;
import so.molfr.somlits.approval.model.SummaryItem;
import so.molfr.somlits.approval.model.SummaryPage;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.repository.HolidayRepository;
import so.molfr.somlits.approval.repository.RequestRepository;
import so.molfr.somlits.approval.repository.TypeRepository;
import so.molfr.somlits.approval.util.Cursor;
import so.molfr.somlits.approval.util.Ids;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;

/** What administrators and auditors do: watch the queues, reassign, and set routes and holidays. */
@Service
public class AdminService {
    private static final int LARGEST_PAGE = 100;
    private static final int MOST_HOLIDAYS = 60;

    private final TypeRepository types;
    private final RequestRepository requests;
    private final AssignmentRepository assignments;
    private final HolidayRepository holidays;
    private final RoutingService routing;
    private final StaffDirectory directory;
    private final OrgClient org;
    private final AuditClient audit;
    private final Clock clock;

    public AdminService(TypeRepository types, RequestRepository requests, AssignmentRepository assignments,
                        HolidayRepository holidays, RoutingService routing, StaffDirectory directory, OrgClient org,
                        AuditClient audit, Clock clock) {
        this.types = types;
        this.requests = requests;
        this.assignments = assignments;
        this.holidays = holidays;
        this.routing = routing;
        this.directory = directory;
        this.org = org;
        this.audit = audit;
        this.clock = clock;
    }

    public SummaryPage list(String status, String cursor, int limit) {
        if (!Caller.has("R22", Scope.NATIONAL, org)) {
            Caller.require("R21", Scope.NATIONAL, org);
        }
        if (limit < 1 || limit > LARGEST_PAGE) {
            throw new ApprovalException("BAD_VALUE", 422, "limit is 1 to " + LARGEST_PAGE);
        }
        Cursor after = Cursor.read(cursor);
        Instant now = clock.instant();
        boolean completed = "COMPLETED".equals(status);
        List<SummaryItem> items;
        if (completed) {
            items = requests.findCompleted(after, limit + 1);
        } else if ("OPEN".equals(status)) {
            items = requests.findOpen(false, false, now, after, limit + 1);
        } else if ("OVERDUE".equals(status)) {
            items = requests.findOpen(true, false, now, after, limit + 1);
        } else if ("ESCALATED".equals(status)) {
            items = requests.findOpen(false, true, now, after, limit + 1);
        } else {
            throw new ApprovalException("BAD_VALUE", 422, "status is OPEN, OVERDUE, ESCALATED or COMPLETED");
        }
        String next = null;
        if (items.size() > limit) {
            items = new ArrayList<>(items.subList(0, limit));
            SummaryItem last = items.get(limit - 1);
            Instant time = last.getDueAt();
            if (completed) {
                time = last.getCreatedAt();
            }
            next = Cursor.write(time, last.getRequestId());
        }
        return new SummaryPage(items, next);
    }

    /** Gives the primary's turn to another person who holds the role (BR-ADM-03). */
    @Transactional
    public void reassign(UUID requestId, Reassignment input) {
        ApprovalRecord record = requests.find(requestId);
        if (record == null) {
            throw new ApprovalException("NOT_FOUND", 404, "No such approval request");
        }
        Assignment primary = primaryOf(requestId);
        // Rights are needed over the level the approval is routed to, not where the request came from.
        Scope area = Scope.NATIONAL;
        if (primary != null) {
            area = new Scope(primary.getScopeLevel(), primary.getScopeCode());
        } else if (record.getDistrictCode() != null) {
            area = Scope.district(record.getDistrictCode());
        }
        Caller.require("R21", area, org);
        String reason = input.getReason();
        if (reason == null || reason.isBlank()) {
            throw new ApprovalException("REASON_REQUIRED", 422, "Give a reason");
        }
        if (reason.length() > 500 || input.getAccountId() == null || input.getRoleCode() == null) {
            throw new ApprovalException("BAD_VALUE", 422, "Give accountId, roleCode and a reason of at most 500");
        }
        try {
            PersonalData.refuseInText(reason);
        } catch (IllegalArgumentException e) {
            throw new ApprovalException("PERSONAL_DATA", 422, e.getMessage());
        }
        if (input.getAccountId().equals(record.getRequesterId())
                || Ids.split(record.getExcluded()).contains(input.getAccountId())) {
            throw new ApprovalException("OWN_REQUEST", 422, "That person raised or registered this request");
        }
        if (!mayTakeOver(record.getTypeCode(), input.getRoleCode())) {
            throw new ApprovalException("BAD_VALUE", 422, "Only an approving role or an administrator may take this");
        }
        if (!requests.lockOpen(requestId)) {
            throw new ApprovalException("ALREADY_DECIDED", 409, "This request is not waiting for a decision");
        }
        if (primary == null || !directory.holders(input.getRoleCode(), primary.getScopeLevel().name(),
                primary.getScopeCode()).contains(input.getAccountId())) {
            throw new ApprovalException("BAD_VALUE", 422, "That person does not hold the role in this area");
        }
        Instant now = clock.instant();
        assignments.reassign(requestId, input.getRoleCode(), input.getAccountId(), now);
        requests.addHistory(requestId, now, "REASSIGNED", Caller.access().accountId(), reason);
        audit.record(AuditEvent.of("APPROVAL_REASSIGNED").record("APPROVAL", requestId)
                .district(record.getDistrictCode()).reason(reason).build());
    }

    public List<Route> routes() {
        Caller.require("R21", Scope.NATIONAL, org);
        return types.findAllRoutes();
    }

    /** Applies to requests raised from now on. */
    @Transactional
    public void saveRoute(Route route) {
        Caller.require("R21", Scope.NATIONAL, org);
        if (route.getTypeCode() == null || types.find(route.getTypeCode()) == null) {
            throw new ApprovalException("UNKNOWN_TYPE", 422, "No such approval type");
        }
        boolean tier = "PRIMARY".equals(route.getTier()) || "SECONDARY".equals(route.getTier())
                || "ADMIN".equals(route.getTier());
        if (!tier || route.getScopeLevel() == null || route.getRoleCode() == null
                || !route.getRoleCode().matches("[A-Z0-9_]{2,20}")) {
            throw new ApprovalException("BAD_VALUE", 422, "Give tier, roleCode and scopeLevel");
        }
        String before = null;
        for (Route old : types.findRoutes(route.getTypeCode())) {
            if (old.getTier().equals(route.getTier())) {
                before = describe(old);
            }
        }
        types.saveRoute(route);
        audit.record(AuditEvent.of("APPROVAL_ROUTE_CHANGED")
                .record("APPROVAL_ROUTE", UUID.nameUUIDFromBytes((route.getTypeCode() + route.getTier()).getBytes()))
                .change(before, describe(route)).build());
    }

    /**
     * Which approvers are missing or are the same person. Routes by area are checked only for the
     * district asked about.
     */
    public List<Coverage> coverage(String district) {
        Caller.require("R21", Scope.NATIONAL, org);
        if (district != null && !district.matches("\\d{4}")) {
            throw new ApprovalException("BAD_VALUE", 422, "A district code has four digits");
        }
        List<Coverage> rows = new ArrayList<>();
        List<UUID> primaries = new ArrayList<>();
        // Routes come ordered by type and tier: ADMIN, PRIMARY, SECONDARY.
        List<Route> routes = types.findAllRoutes();
        for (Route route : routes) {
            if (route.getTier().equals("PRIMARY")) {
                List<UUID> holders = holdersOf(route, district);
                if (holders != null && holders.size() == 1) {
                    primaries.add(holders.get(0));
                }
            }
        }
        for (Route route : routes) {
            List<UUID> holders = holdersOf(route, district);
            if (holders == null) {
                continue;
            }
            String problem = "OK";
            if (holders.isEmpty()) {
                problem = "MISSING";
            } else if (!route.getTier().equals("PRIMARY") && holders.size() == 1
                    && primaries.contains(holders.get(0))) {
                problem = "SAME_PERSON";
            }
            rows.add(new Coverage(route.getTypeCode(), route.getTier(), route.getRoleCode(),
                    areaCode(route, district), holders.size(), problem));
        }
        return rows;
    }

    public List<Holiday> holidays(int year) {
        Caller.require("R21", Scope.NATIONAL, org);
        requireYear(year);
        return holidays.find(year);
    }

    /** Replaces the holidays of one year. Due dates already set do not move. */
    @Transactional
    public void saveHolidays(HolidayYear input) {
        Caller.require("R21", Scope.NATIONAL, org);
        requireYear(input.getYear());
        List<Holiday> days = input.getHolidays();
        if (days == null || days.size() > MOST_HOLIDAYS) {
            throw new ApprovalException("BAD_VALUE", 422, "Give at most " + MOST_HOLIDAYS + " holidays");
        }
        holidays.deleteYear(input.getYear());
        for (Holiday holiday : days) {
            if (holiday == null || holiday.getDay() == null || holiday.getDay().getYear() != input.getYear()
                    || holiday.getName() == null || holiday.getName().isBlank() || holiday.getName().length() > 100) {
                throw new ApprovalException("BAD_VALUE", 422, "Each holiday needs a day in that year and a name");
            }
            holidays.insert(holiday);
        }
        audit.record(AuditEvent.of("HOLIDAYS_CHANGED")
                .record("HOLIDAY_YEAR", UUID.nameUUIDFromBytes(String.valueOf(input.getYear()).getBytes()))
                .change(null, "{\"count\":" + days.size() + "}").build());
    }

    private Assignment primaryOf(UUID requestId) {
        for (Assignment assignment : assignments.find(requestId)) {
            if (assignment.getTier().equals("PRIMARY")) {
                return assignment;
            }
        }
        return null;
    }

    private boolean mayTakeOver(String typeCode, String roleCode) {
        if (roleCode.equals("R21") || roleCode.equals("MOLFR_ADM")) {
            return true;
        }
        for (Route route : types.findRoutes(typeCode)) {
            if (route.getRoleCode().equals(roleCode)) {
                return true;
            }
        }
        return false;
    }

    private List<UUID> holdersOf(Route route, String district) {
        if (route.getScopeLevel() != ScopeLevel.NATIONAL && district == null) {
            return null;
        }
        return directory.holders(route.getRoleCode(), route.getScopeLevel().name(), areaCode(route, district));
    }

    private String areaCode(Route route, String district) {
        return routing.scopeCode(route.getScopeLevel(), district);
    }

    private static void requireYear(int year) {
        if (year < 2000 || year > 2100) {
            throw new ApprovalException("BAD_VALUE", 422, "Give a year");
        }
    }

    private static String describe(Route route) {
        return "{\"role\":\"" + route.getRoleCode() + "\",\"level\":\"" + route.getScopeLevel() + "\"}";
    }
}
