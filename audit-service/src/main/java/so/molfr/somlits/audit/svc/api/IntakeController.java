package so.molfr.somlits.audit.svc.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.UUID;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.svc.app.AuditWriter;
import so.molfr.somlits.common.ApiException;

/** Where the other services deliver their entries. */
@RestController
class IntakeController {
    private final AuditWriter trail;

    IntakeController(AuditWriter trail) { this.trail = trail; }

    record Batch(List<UUID> refused) {}

    /** Many entries in one go. The sender keeps the refused ones, and everything if this call fails. */
    @PostMapping("/internal/audit/batch")
    Batch receiveAll(@RequestBody List<AuditEvent> events) {
        return new Batch(trail.saveAll(events));
    }

    @PostMapping("/internal/audit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(@RequestBody AuditEvent event) {
        try {
            trail.save(event);
        } catch (ApiException refused) {
            // The sender keeps retrying, so say here that an entry is not getting in.
            if (event.entryId() != null) trail.refused(event.entryId(), refused.getMessage());
            throw refused;
        }
    }
}
