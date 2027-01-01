package so.molfr.somlits.audit.svc.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.svc.app.AuditWriter;
import so.molfr.somlits.common.ApiException;

/** Where the other services deliver their entries. */
@RestController
class IntakeController {
    private final AuditWriter trail;

    IntakeController(AuditWriter trail) { this.trail = trail; }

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
