package so.molfr.somlits.approval.controller;

import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.approval.model.CreateBatch;
import so.molfr.somlits.approval.model.CreateResult;
import so.molfr.somlits.approval.model.CreateResults;
import so.molfr.somlits.approval.model.NewApproval;
import so.molfr.somlits.approval.model.ResubmitRequest;
import so.molfr.somlits.approval.model.StatusView;
import so.molfr.somlits.approval.service.ApprovalService;
import so.molfr.somlits.common.ApiException;

/** What the other services call; /internal needs the internal key. */
@RestController
public class InternalApprovalController {
    private static final int MAX_REQUESTS = 500;
    private static final Logger log = LoggerFactory.getLogger(InternalApprovalController.class);

    private final ApprovalService approvalService;

    public InternalApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    /** One result for each item, in order; a refused item does not stop the others. */
    @PostMapping("/internal/approvals")
    public CreateResults create(@RequestBody CreateBatch batch) {
        List<NewApproval> requests = batch.getRequests();
        if (requests == null || requests.isEmpty() || requests.size() > MAX_REQUESTS) {
            throw new ApprovalException("BAD_VALUE", 422, "Give 1 to " + MAX_REQUESTS + " requests");
        }
        List<CreateResult> results = new ArrayList<>();
        for (NewApproval request : requests) {
            String key = null;
            if (request != null) {
                key = request.getRequestKey();
            }
            try {
                CreateResult result = approvalService.create(request);
                result.setRequestKey(key);
                results.add(result);
            } catch (ApiException e) {
                results.add(new CreateResult(key, null, null, e.code(), e.getMessage()));
            } catch (RuntimeException e) {
                log.error("Request {} could not be saved: {}", results.size() + 1, e.getClass().getName());
                results.add(new CreateResult(key, null, null, "FAILED", "This item could not be saved"));
            }
        }
        return new CreateResults(results);
    }

    @GetMapping("/internal/approvals/{id}")
    public StatusView status(@PathVariable UUID id) {
        return approvalService.status(id);
    }

    @PostMapping("/internal/approvals/{id}/resubmit")
    public StatusView resubmit(@PathVariable UUID id, @RequestBody ResubmitRequest request) {
        return approvalService.resubmit(id, request.getChecks());
    }
}
