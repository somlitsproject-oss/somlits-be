package so.molfr.somlits.auth.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;

/** The other services ask here what a signed-in user may do. /internal needs the internal key. */
@RestController
public class InternalAccessController {
    private final AccessClient accessClient;

    public InternalAccessController(AccessClient accessClient) {
        this.accessClient = accessClient;
    }

    @GetMapping("/internal/access")
    public Access access(@RequestParam String issuer, @RequestParam String subject,
                         @RequestParam(required = false) String sid) {
        return accessClient.accessOf(issuer, subject, sid);
    }
}
