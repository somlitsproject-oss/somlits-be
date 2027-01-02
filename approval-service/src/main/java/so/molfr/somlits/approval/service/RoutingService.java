package so.molfr.somlits.approval.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.model.Route;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.repository.TypeRepository;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;

/** Gives a request to its primary approver and the backups, and says which of them the caller is. */
@Service
public class RoutingService {
    private final TypeRepository types;
    private final AssignmentRepository assignments;
    private final WorkingDayService workingDays;
    private final OrgClient org;

    public RoutingService(TypeRepository types, AssignmentRepository assignments, WorkingDayService workingDays,
                          OrgClient org) {
        this.types = types;
        this.assignments = assignments;
        this.workingDays = workingDays;
        this.org = org;
    }

    /**
     * The primary may act at once, the secondary from the target time, MoLFR Administration one more
     * target period later (decision D2).
     */
    public void assign(ApprovalRecord record, Instant now, int targetDays) {
        int reminderDays = types.find(record.getTypeCode()).getReminderDays();
        for (Route route : types.findRoutes(record.getTypeCode())) {
            Instant activeFrom = now;
            if (route.getTier().equals("SECONDARY")) {
                activeFrom = record.getDueAt();
            } else if (route.getTier().equals("ADMIN")) {
                activeFrom = workingDays.dueAt(record.getDueAt(), targetDays);
            }
            String scopeCode = scopeCode(route.getScopeLevel(), record.getDistrictCode());
            Instant remindAt = null;
            if (route.getTier().equals("PRIMARY") && reminderDays > 0) {
                remindAt = workingDays.remindAt(record.getDueAt(), reminderDays);
            }
            assignments.insert(new Assignment(record.getRequestId(), route.getTier(), record.getTypeCode(),
                    route.getRoleCode(), route.getScopeLevel(), scopeCode, route.getAccountId(), activeFrom,
                    record.getDueAt()), remindAt);
        }
    }

    /** The assignments of a request that belong to the signed-in user. */
    public List<Assignment> ofCaller(List<Assignment> all) {
        UUID me = Caller.access().accountId();
        List<Assignment> mine = new ArrayList<>();
        for (Assignment assignment : all) {
            boolean named = assignment.getAccountId() == null || assignment.getAccountId().equals(me);
            Scope area = new Scope(assignment.getScopeLevel(), assignment.getScopeCode());
            if (named && Caller.has(assignment.getRoleCode(), area, org)) {
                mine.add(assignment);
            }
        }
        return mine;
    }

    String scopeCode(ScopeLevel level, String district) {
        if (level == ScopeLevel.NATIONAL) {
            return "ALL";
        }
        if (district == null) {
            throw new ApprovalException("BAD_VALUE", 422, "This approval is routed by area: give the district");
        }
        if (level == ScopeLevel.DISTRICT) {
            return district;
        }
        String region = district.substring(0, 2);
        if (level == ScopeLevel.REGION) {
            return region;
        }
        if (level == ScopeLevel.STATE && org.stateOfRegion(region).isPresent()) {
            return org.stateOfRegion(region).get();
        }
        throw new ApprovalException("BAD_VALUE", 422, "No approver area for district " + district);
    }
}
