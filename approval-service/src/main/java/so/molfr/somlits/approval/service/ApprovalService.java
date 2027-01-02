package so.molfr.somlits.approval.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.ApprovalType;
import so.molfr.somlits.approval.model.ApprovalView;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.model.Check;
import so.molfr.somlits.approval.model.CreateResult;
import so.molfr.somlits.approval.model.DecisionRecord;
import so.molfr.somlits.approval.model.NewApproval;
import so.molfr.somlits.approval.model.StatusView;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.repository.RequestRepository;
import so.molfr.somlits.approval.repository.TypeRepository;
import so.molfr.somlits.approval.util.Ids;
import so.molfr.somlits.approval.util.RequestIds;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.OrgClient;
import so.molfr.somlits.settings.api.SettingsClient;

/** Raising, resubmitting and reading approval requests. */
@Service
public class ApprovalService {
    private static final int MAX_CHECKS = 50;
    private static final int MAX_EXCLUDED = 20;

    private final TypeRepository types;
    private final RequestRepository requests;
    private final AssignmentRepository assignments;
    private final RoutingService routing;
    private final WorkingDayService workingDays;
    private final OutcomeService outcomes;
    private final SettingsClient settings;
    private final OrgClient org;
    private final AuditClient audit;
    private final ObjectMapper json;
    private final Clock clock;

    public ApprovalService(TypeRepository types, RequestRepository requests, AssignmentRepository assignments,
                           RoutingService routing, WorkingDayService workingDays, OutcomeService outcomes,
                           SettingsClient settings, OrgClient org, AuditClient audit, ObjectMapper json,
                           Clock clock) {
        this.types = types;
        this.requests = requests;
        this.assignments = assignments;
        this.routing = routing;
        this.workingDays = workingDays;
        this.outcomes = outcomes;
        this.settings = settings;
        this.org = org;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** Safe to repeat: the same key gives back the request made the first time. */
    @Transactional
    public CreateResult create(NewApproval input) {
        validate(input);
        ApprovalType type = types.find(input.getTypeCode());
        if (type == null) {
            throw new ApprovalException("UNKNOWN_TYPE", 422, "No such approval type");
        }
        // Whole milliseconds, because the id carries the time.
        Instant now = Instant.ofEpochMilli(clock.instant().toEpochMilli());
        UUID id = RequestIds.create(now);
        if (!requests.insertKey(type.getOwnerService(), input.getRequestKey(), id)) {
            return existing(type, input);
        }
        ApprovalRecord record = new ApprovalRecord(id, now, type.getTypeCode(), input.getRequesterId(),
                input.getSubjectType(), input.getSubjectId(), input.getDistrictCode(), input.getChannel(),
                input.getDeviceId(), write(input.getChecks()), Ids.join(input.getExcludedApprovers()),
                "PENDING", 1, null, null);
        if (!isRequired(type, record.getDistrictCode())) {
            return autoApprove(type, record);
        }
        int days = targetDays(type);
        record.setDueAt(workingDays.dueAt(now, days));
        open(record, now, days);
        requests.insert(record);
        requests.addHistory(id, now, "CREATED", record.getRequesterId(), null);
        audit(record, "APPROVAL_REQUESTED", record.getRequesterId());
        return new CreateResult(input.getRequestKey(), id, record.getStatus(), null, null);
    }

    /** A returned request goes round again with new check results. */
    @Transactional
    public StatusView resubmit(UUID requestId, List<Check> checks) {
        ApprovalRecord record = load(requestId);
        if (record.getStatus().equals("PENDING")) {
            throw new ApprovalException("ALREADY_PENDING", 409, "This request is already waiting for a decision");
        }
        if (!record.getStatus().equals("RETURNED")) {
            throw new ApprovalException("ALREADY_DECIDED", 409, "Only a returned request can be sent again");
        }
        validateChecks(checks);
        requireEarlierFailures(record, checks);
        ApprovalType type = types.find(record.getTypeCode());
        Instant now = clock.instant();
        int days = targetDays(type);
        record.setRound(record.getRound() + 1);
        record.setChecks(write(checks));
        record.setDueAt(workingDays.dueAt(now, days));
        if (!requests.reopen(record)) {
            throw new ApprovalException("ALREADY_PENDING", 409, "This request was just sent again");
        }
        open(record, now, days);
        requests.addHistory(requestId, now, "RESUBMITTED", record.getRequesterId(), null);
        audit(record, "APPROVAL_RESUBMITTED", record.getRequesterId());
        return status(requestId);
    }

    public StatusView status(UUID requestId) {
        ApprovalRecord record = load(requestId);
        String choice = null;
        String reason = null;
        UUID decidedBy = null;
        for (DecisionRecord decision : requests.findDecisions(record)) {
            if (decision.getRound() == record.getRound()) {
                choice = decision.getChoice();
                reason = decision.getReason();
                decidedBy = decision.getDecidedBy();
            }
        }
        return new StatusView(requestId, record.getTypeCode(), record.getStatus(), record.getRound(),
                record.getDueAt(), record.getDecidedAt(), choice, reason,
                decidedBy, record.getSubjectId());
    }

    /** For its approvers, whoever raised or decided it, and national administrators and auditors. */
    public ApprovalView view(UUID requestId) {
        ApprovalRecord record = load(requestId);
        UUID me = Caller.access().accountId();
        List<Assignment> mine = routing.ofCaller(assignments.find(requestId));
        List<DecisionRecord> decisions = requests.findDecisions(record);
        boolean allowed = !mine.isEmpty() || me.equals(record.getRequesterId());
        for (DecisionRecord decision : decisions) {
            if (me.equals(decision.getDecidedBy())) {
                allowed = true;
            }
        }
        Scope area = Scope.NATIONAL;
        if (record.getDistrictCode() != null) {
            area = Scope.district(record.getDistrictCode());
        }
        if (!allowed && !Caller.has("R21", area, org) && !Caller.has("R22", area, org)) {
            throw new AccessDeniedException("You may not see this request");
        }
        boolean canDecide = false;
        for (Assignment assignment : mine) {
            if (!assignment.getActiveFrom().isAfter(clock.instant())) {
                canDecide = true;
            }
        }
        if (me.equals(record.getRequesterId()) || Ids.split(record.getExcluded()).contains(me)) {
            canDecide = false;
        }
        return new ApprovalView(requestId, record.getTypeCode(), record.getStatus(), record.getRound(),
                record.getRequesterId(), record.getSubjectType(), record.getSubjectId(), record.getDistrictCode(),
                record.getCreatedAt(), record.getDueAt(), canDecide, readChecks(record), decisions,
                requests.findHistory(record));
    }

    ApprovalRecord load(UUID requestId) {
        ApprovalRecord record = requests.find(requestId);
        if (record == null) {
            throw new ApprovalException("NOT_FOUND", 404, "No such approval request");
        }
        return record;
    }

    List<Check> readChecks(ApprovalRecord record) {
        try {
            return json.readValue(record.getChecks(), new TypeReference<List<Check>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored checks cannot be read", e);
        }
    }

    /** Leaving a failed check out must not count as passing it. */
    private void requireEarlierFailures(ApprovalRecord record, List<Check> checks) {
        for (Check earlier : readChecks(record)) {
            boolean blocking = !earlier.isPassed() && Boolean.TRUE.equals(earlier.getMandatory());
            if (blocking && !hasRule(checks, earlier.getRule())) {
                throw new ApprovalException("CHECKS_MISSING", 422, "Send the result of check " + earlier.getRule());
            }
        }
    }

    private static boolean hasRule(List<Check> checks, String rule) {
        if (checks == null) {
            return false;
        }
        for (Check check : checks) {
            if (check.getRule().equals(rule)) {
                return true;
            }
        }
        return false;
    }

    private void open(ApprovalRecord record, Instant now, int days) {
        if (!requests.insertOpen(record)) {
            throw new ApprovalException("ALREADY_PENDING", 409, "This record is already waiting for approval");
        }
        routing.assign(record, now, days);
    }

    private CreateResult existing(ApprovalType type, NewApproval input) {
        ApprovalRecord first = load(requests.findByKey(type.getOwnerService(), input.getRequestKey()));
        boolean same = first.getTypeCode().equals(type.getTypeCode())
                && first.getSubjectType().equals(input.getSubjectType())
                && first.getSubjectId().equals(input.getSubjectId());
        if (!same) {
            throw new ApprovalException("KEY_REUSED", 422, "This request key was used for something else");
        }
        return new CreateResult(input.getRequestKey(), first.getRequestId(), first.getStatus(), null, null);
    }

    private CreateResult autoApprove(ApprovalType type, ApprovalRecord record) {
        Instant now = record.getCreatedAt();
        record.setStatus("AUTO_APPROVED");
        record.setDecidedAt(now);
        requests.insert(record);
        requests.addHistory(record.getRequestId(), now, "AUTO_APPROVED", null, "Approval is switched off");
        audit(record, "APPROVAL_AUTO_APPROVED", record.getRequesterId());
        DecisionRecord decision = new DecisionRecord(1, "APPROVE", "APPROVED", null, null, now, null, null, null);
        outcomes.queue(record, decision, type.getOwnerService());
        return new CreateResult(null, record.getRequestId(), record.getStatus(), null, null);
    }

    /** Only A1 to A3 have a switch (decision D10). When settings cannot be read, approval stays on. */
    private boolean isRequired(ApprovalType type, String district) {
        if (!type.isCanSwitchOff()) {
            return true;
        }
        Key<Boolean> key = new Key<>("approval." + type.getTypeCode() + ".required", Boolean.class, "true");
        return settings.get(key, district);
    }

    private int targetDays(ApprovalType type) {
        if (type.isSameDay()) {
            return 0;
        }
        Key<Integer> key = new Key<>("approval." + type.getTypeCode() + ".sla-days", Integer.class,
                String.valueOf(type.getTargetDays()));
        return Math.max(1, Math.min(60, settings.get(key)));
    }

    private void audit(ApprovalRecord record, String action, UUID actor) {
        audit.record(AuditEvent.of(action).actor(actor, null).record("APPROVAL", record.getRequestId())
                .district(record.getDistrictCode()).build());
    }

    private String write(List<Check> checks) {
        List<Check> stored = new ArrayList<>();
        if (checks != null) {
            for (Check check : checks) {
                // A possible duplicate only flags; a person decides (FR-DP-09, decision D1).
                boolean mandatory = !Boolean.FALSE.equals(check.getMandatory()) && !check.getRule().equals("DUPLICATE");
                stored.add(new Check(check.getRule(), check.isPassed(), mandatory, check.getDetail()));
            }
        }
        try {
            return json.writeValueAsString(stored);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Checks cannot be written", e);
        }
    }

    private void validate(NewApproval input) {
        if (input == null) {
            throw new ApprovalException("BAD_VALUE", 422, "The request is empty");
        }
        require(input.getRequestKey(), 200, "requestKey");
        require(input.getTypeCode(), 10, "typeCode");
        require(input.getSubjectType(), 50, "subjectType");
        require(input.getSubjectId(), 100, "subjectId");
        if (input.getRequesterId() == null) {
            throw new ApprovalException("BAD_VALUE", 422, "Give requesterId");
        }
        if (input.getDistrictCode() != null && !input.getDistrictCode().matches("\\d{4}")) {
            throw new ApprovalException("BAD_VALUE", 422, "A district code has four digits");
        }
        if (input.getChannel() != null && input.getChannel().length() > 10
                || input.getDeviceId() != null && input.getDeviceId().length() > 40) {
            throw new ApprovalException("BAD_VALUE", 422, "channel or deviceId is too long");
        }
        if (input.getExcludedApprovers() != null && input.getExcludedApprovers().size() > MAX_EXCLUDED) {
            throw new ApprovalException("BAD_VALUE", 422, "Too many excluded approvers");
        }
        if (input.getExcludedApprovers() != null && input.getExcludedApprovers().contains(null)) {
            throw new ApprovalException("BAD_VALUE", 422, "An excluded approver is empty");
        }
        refusePersonalData(input.getSubjectId());
        validateChecks(input.getChecks());
    }

    private void validateChecks(List<Check> checks) {
        if (checks == null) {
            return;
        }
        if (checks.size() > MAX_CHECKS) {
            throw new ApprovalException("BAD_VALUE", 422, "Too many checks");
        }
        for (Check check : checks) {
            if (check == null || check.getRule() == null || !check.getRule().matches("[A-Z_]{1,50}")) {
                throw new ApprovalException("BAD_VALUE", 422, "A check needs a rule code");
            }
            if (check.getDetail() != null && check.getDetail().length() > 200) {
                throw new ApprovalException("BAD_VALUE", 422, "A check detail is at most 200 characters");
            }
            refusePersonalData(check.getDetail());
            try {
                // shortcut: numbers only; names cannot be detected, so callers must send codes.
                PersonalData.refuseInText(check.getDetail());
            } catch (IllegalArgumentException e) {
                throw new ApprovalException("PERSONAL_DATA", 422, e.getMessage());
            }
        }
    }

    private static void require(String value, int longest, String name) {
        if (value == null || value.isBlank() || value.length() > longest) {
            throw new ApprovalException("BAD_VALUE", 422, "Give " + name + ", at most " + longest + " characters");
        }
    }

    private static void refusePersonalData(String value) {
        try {
            PersonalData.refuse(value);
        } catch (IllegalArgumentException e) {
            throw new ApprovalException("PERSONAL_DATA", 422, e.getMessage());
        }
    }
}
