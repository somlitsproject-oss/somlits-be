package so.molfr.somlits.auth.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;

@RestController
class InternalAccessController {
    private final AccessClient accounts;

    InternalAccessController(AccessClient accounts) { this.accounts = accounts; }

    @GetMapping("/internal/access")
    Access access(@RequestParam String issuer, @RequestParam String subject,
                  @RequestParam(required = false) String sid) {
        return accounts.accessOf(issuer, subject, sid);
    }
}
