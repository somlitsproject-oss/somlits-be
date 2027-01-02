package so.molfr.somlits.approval.controller;

import so.molfr.somlits.audit.PersonalData;
import org.springframework.web.bind.annotation.RequestHeader;
import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.ApprovalView;
import so.molfr.somlits.approval.model.BulkDecision;
import so.molfr.somlits.approval.model.BulkDecisionRequest;
import so.molfr.somlits.approval.model.DecisionRequest;
import so.molfr.somlits.approval.model.DecisionResult;
import so.molfr.somlits.approval.model.DecisionResults;
import so.molfr.somlits.approval.model.TaskPage;
import so.molfr.somlits.approval.service.ApprovalService;
import so.molfr.somlits.approval.service.DecisionService;
import so.molfr.somlits.approval.service.TaskService;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;

/** What approvers call. */
@RestController
@RequestMapping("/v1/approvals")
public class ApprovalController {
    private static final int MAX_DECISIONS = 100;
    private static final Logger log = LoggerFactory.getLogger(ApprovalController.class);

    private final ApprovalService approvalService;
    private final DecisionService decisionService;
    private final TaskService taskService;
    private final AuditClient audit;

    public ApprovalController(ApprovalService approvalService, DecisionService decisionService,
                              TaskService taskService, AuditClient audit) {
        this.approvalService = approvalService;
        this.decisionService = decisionService;
        this.taskService = taskService;
        this.audit = audit;
    }

    @GetMapping("/tasks")
    public TaskPage tasks(@RequestParam(required = false) String type,
                          @RequestParam(required = false) String cursor,
                          @RequestParam(defaultValue = "50") int limit) {
        return taskService.tasks(type, cursor, limit);
    }

    @GetMapping("/{id}")
    public ApprovalView view(@PathVariable UUID id) {
        return approvalService.view(id);
    }

    @PostMapping("/{id}/decision")
    public DecisionResult decide(@PathVariable UUID id, @RequestBody DecisionRequest request,
                                 @RequestHeader(name = "X-Device-Id", required = false) String deviceId) {
        return decisionService.decide(id, request, checkedDevice(deviceId));
    }

    /** Up to 100 at once, each on its own. */
    @PostMapping("/decisions")
    public DecisionResults decideMany(@RequestBody BulkDecisionRequest request,
                                      @RequestHeader(name = "X-Device-Id", required = false) String deviceId) {
        List<BulkDecision> decisions = request.getDecisions();
        if (decisions == null || decisions.isEmpty() || decisions.size() > MAX_DECISIONS) {
            throw new ApprovalException("BAD_VALUE", 422, "Give 1 to " + MAX_DECISIONS + " decisions");
        }
        List<DecisionResult> results = new ArrayList<>();
        for (BulkDecision item : decisions) {
            results.add(decideOne(item, checkedDevice(deviceId)));
        }
        return new DecisionResults(results);
    }

    private DecisionResult decideOne(BulkDecision item, String deviceId) {
        if (item == null || item.getRequestId() == null) {
            return new DecisionResult(null, null, null, 0, "BAD_VALUE", "Give requestId");
        }
        UUID id = item.getRequestId();
        try {
            return decisionService.decide(id,
                    new DecisionRequest(item.getChoice(), item.getReason(), item.getNote(), item.getOverrideReason()),
                    deviceId);
        } catch (ApiException e) {
            refused(id, e.status() == 403);
            return new DecisionResult(id, null, null, 0, e.code(), e.getMessage());
        } catch (AccessDeniedException e) {
            refused(id, true);
            return new DecisionResult(id, null, null, 0, "FORBIDDEN", "You are not allowed to do this");
        } catch (RuntimeException e) {
            // The class only: a database error message can repeat what the caller typed.
            log.error("Decision on {} failed: {}", id, e.getClass().getName());
            return new DecisionResult(id, null, null, 0, "FAILED", "This item could not be saved");
        }
    }

    /** The same rule the audit trail uses for a device id: a bad header is left out, not refused. */
    private static String checkedDevice(String deviceId) {
        if (deviceId == null || !deviceId.matches("[A-Za-z0-9-]{1,40}") || PersonalData.looksLikeNumber(deviceId)) {
            return null;
        }
        return deviceId;
    }

    /** The shared error handler audits a refused call; a refused item inside a list is audited here. */
    private void refused(UUID id, boolean denied) {
        if (denied) {
            audit.recordAlways(AuditEvent.of("ACCESS_DENIED").outcome(AuditEvent.Outcome.DENIED)
                    .record("APPROVAL", id).build());
        }
    }
}
