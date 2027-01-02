package so.molfr.somlits.approval.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.model.Check;
import so.molfr.somlits.approval.model.Choice;
import so.molfr.somlits.approval.model.DecisionRecord;
import so.molfr.somlits.approval.model.DecisionRequest;
import so.molfr.somlits.approval.model.DecisionResult;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.repository.RequestRepository;
import so.molfr.somlits.approval.repository.TypeRepository;
import so.molfr.somlits.approval.util.Ids;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.security.Caller;

/** Records one decision for each round of a request. */
@Service
public class DecisionService {
    private static final int LONGEST_TEXT = 500;

    private final ApprovalService approvals;
    private final TypeRepository types;
    private final RequestRepository requests;
    private final AssignmentRepository assignments;
    private final RoutingService routing;
    private final OutcomeService outcomes;
    private final AuditClient audit;
    private final Clock clock;

    public DecisionService(ApprovalService approvals, TypeRepository types, RequestRepository requests,
                           AssignmentRepository assignments, RoutingService routing, OutcomeService outcomes,
                           AuditClient audit, Clock clock) {
        this.approvals = approvals;
        this.types = types;
        this.requests = requests;
        this.assignments = assignments;
        this.routing = routing;
        this.outcomes = outcomes;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public DecisionResult decide(UUID requestId, DecisionRequest input, String deviceId) {
        ApprovalRecord record = approvals.load(requestId);
        Choice choice = findChoice(record.getTypeCode(), input.getChoice());
        UUID me = Caller.access().accountId();
        if (!record.getStatus().equals("PENDING")) {
            return repeat(record, choice, me);
        }
        List<Assignment> mine = routing.ofCaller(assignments.find(requestId));
        if (mine.isEmpty()) {
            if (!requests.isOpen(requestId)) {
                throw alreadyDecided();
            }
            throw new AccessDeniedException("This request is not yours to decide");
        }
        // Separation of duties has no override (FR-UR-44, FR-UR-83).
        if (me.equals(record.getRequesterId()) || Ids.split(record.getExcluded()).contains(me)) {
            throw new ApprovalException("OWN_REQUEST", 403, "You raised or registered this, so another must decide");
        }
        checkText(input.getReason());
        checkText(input.getNote());
        checkText(input.getOverrideReason());
        if (choice.isReasonRequired() && isBlank(input.getReason())) {
            throw new ApprovalException("REASON_REQUIRED", 422, "Give a reason");
        }
        Instant now = clock.instant();
        boolean override = choice.getResult().equals("APPROVED") && hasFailedCheck(record);
        Assignment acting;
        if (override) {
            acting = backup(mine);
            if (acting == null || isBlank(input.getOverrideReason())) {
                throw new ApprovalException("CHECK_FAILED", 422,
                        "An automatic check failed: only the next level up may approve, with a reason");
            }
        } else {
            acting = active(mine, now);
            if (acting == null) {
                throw new ApprovalException("NOT_YOUR_TURN", 403, "You may decide after the target time has passed");
            }
        }
        if (!requests.removeOpen(requestId, record.getRound())) {
            throw alreadyDecided();
        }
        assignments.deleteAll(requestId);
        String overrideReason = null;
        if (override) {
            overrideReason = input.getOverrideReason();
        }
        DecisionRecord decision = new DecisionRecord(record.getRound(), choice.getChoiceCode(), choice.getResult(), me,
                acting.getTier(), now, input.getReason(), input.getNote(), overrideReason);
        requests.insertDecision(record, decision, deviceId);
        requests.markDecided(record, choice.getResult(), now);
        requests.addHistory(requestId, now, "DECIDED", me, choice.getChoiceCode());
        audit(record, "APPROVAL_" + choice.getResult(), input.getReason());
        if (override) {
            audit(record, "APPROVAL_OVERRIDDEN", overrideReason);
        }
        outcomes.queue(record, decision, types.find(record.getTypeCode()).getOwnerService());
        return new DecisionResult(requestId, choice.getResult(), choice.getChoiceCode(), record.getRound(), null, null);
    }

    /** The same person sending the same choice again gets the same answer. */
    private DecisionResult repeat(ApprovalRecord record, Choice choice, UUID me) {
        for (DecisionRecord decision : requests.findDecisions(record)) {
            if (decision.getRound() == record.getRound() && me.equals(decision.getDecidedBy())
                    && decision.getChoice().equals(choice.getChoiceCode())) {
                return new DecisionResult(record.getRequestId(), record.getStatus(), decision.getChoice(),
                        record.getRound(), null, null);
            }
        }
        throw alreadyDecided();
    }

    private Choice findChoice(String typeCode, String code) {
        for (Choice choice : types.findChoices(typeCode)) {
            if (choice.getChoiceCode().equals(code)) {
                return choice;
            }
        }
        throw new ApprovalException("BAD_VALUE", 422, "That choice does not belong to this approval");
    }

    private boolean hasFailedCheck(ApprovalRecord record) {
        for (Check check : approvals.readChecks(record)) {
            if (!check.isPassed() && Boolean.TRUE.equals(check.getMandatory())) {
                return true;
            }
        }
        return false;
    }

    private static Assignment active(List<Assignment> mine, Instant now) {
        for (Assignment assignment : mine) {
            if (!assignment.getActiveFrom().isAfter(now)) {
                return assignment;
            }
        }
        return null;
    }

    /** A level above the primary approver; it may override before its own turn. */
    private static Assignment backup(List<Assignment> mine) {
        Assignment above = null;
        for (Assignment assignment : mine) {
            // Holding the primary turn too means this person is not a level above it (decision D1).
            if (assignment.getTier().equals("PRIMARY")) {
                return null;
            }
            above = assignment;
        }
        return above;
    }

    private void audit(ApprovalRecord record, String action, String reason) {
        audit.record(AuditEvent.of(action).record("APPROVAL", record.getRequestId())
                .district(record.getDistrictCode()).reason(reason).build());
    }

    private static void checkText(String text) {
        if (text == null) {
            return;
        }
        if (text.length() > LONGEST_TEXT) {
            throw new ApprovalException("BAD_VALUE", 422, "Text is at most " + LONGEST_TEXT + " characters");
        }
        try {
            PersonalData.refuse(text);
            PersonalData.refuseInText(text);
        } catch (IllegalArgumentException e) {
            throw new ApprovalException("PERSONAL_DATA", 422, e.getMessage());
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static ApprovalException alreadyDecided() {
        return new ApprovalException("ALREADY_DECIDED", 409, "Someone has already decided this request");
    }
}
