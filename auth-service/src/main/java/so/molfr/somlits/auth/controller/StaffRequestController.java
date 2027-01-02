package so.molfr.somlits.auth.controller;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.model.ApprovalOutcome;
import so.molfr.somlits.auth.model.StaffRequest;
import so.molfr.somlits.auth.model.StaffRequestResponse;
import so.molfr.somlits.auth.model.StaffRequestView;
import so.molfr.somlits.auth.service.StaffRequestService;

/** Account requests from supervisors, and the answer from the approval service. */
@RestController
public class StaffRequestController {
    private final StaffRequestService service;

    public StaffRequestController(StaffRequestService service) {
        this.service = service;
    }

    @PostMapping("/v1/staff-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public StaffRequestResponse create(@RequestBody StaffRequest request) {
        return service.create(request);
    }

    @GetMapping("/v1/staff-requests/{id}")
    public StaffRequestView view(@PathVariable UUID id) {
        return service.view(id);
    }

    @PutMapping("/v1/staff-requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable UUID id, @RequestBody StaffRequest request) {
        service.update(id, request);
    }

    /** /internal needs the internal key. */
    @PostMapping("/internal/approval-outcomes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void outcome(@RequestBody ApprovalOutcome outcome) {
        service.apply(outcome);
    }
}
