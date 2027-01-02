package so.molfr.somlits.audit.svc.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.svc.model.BatchResponse;
import so.molfr.somlits.audit.svc.service.IntakeService;
import so.molfr.somlits.common.ApiException;

/** Where the other services deliver their entries. */
@RestController
public class IntakeController {
    private final IntakeService intakeService;

    public IntakeController(IntakeService intakeService) {
        this.intakeService = intakeService;
    }

    /** Many entries in one go. The sender keeps the refused ones, and everything if this call fails. */
    @PostMapping("/internal/audit/batch")
    public BatchResponse receiveAll(@RequestBody List<AuditEvent> events) {
        return new BatchResponse(intakeService.saveAll(events));
    }

    @PostMapping("/internal/audit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void receive(@RequestBody AuditEvent event) {
        try {
            intakeService.save(event);
        } catch (ApiException refused) {
            // The sender keeps retrying, so say here that an entry is not getting in.
            if (event.entryId() != null) {
                intakeService.refused(event.entryId(), refused.getMessage());
            }
            throw refused;
        }
    }
}
