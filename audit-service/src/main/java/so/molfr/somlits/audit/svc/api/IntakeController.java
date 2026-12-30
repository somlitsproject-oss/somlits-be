package so.molfr.somlits.audit.svc.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditSink;

/** Where the other services deliver their entries. */
@RestController
class IntakeController {
    private final AuditSink trail;

    IntakeController(AuditSink trail) { this.trail = trail; }

    @PostMapping("/internal/audit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(@RequestBody AuditEvent event) {
        trail.save(event);
    }
}
