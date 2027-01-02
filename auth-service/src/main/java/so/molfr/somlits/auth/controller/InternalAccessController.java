package so.molfr.somlits.auth.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.security.ScopeLevel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;

/** The other services ask here what a signed-in user may do. /internal needs the internal key. */
@RestController
public class InternalAccessController {
    private final AccessClient accessClient;

    private final AccountService accountService;

    public InternalAccessController(AccessClient accessClient, AccountService accountService) {
        this.accessClient = accessClient;
        this.accountService = accountService;
    }

    /** Who holds a role in an area, for the approval service. */
    @GetMapping("/internal/role-holders")
    public Map<String, List<UUID>> holders(@RequestParam String role, @RequestParam ScopeLevel level,
                                           @RequestParam String code) {
        return Map.of("accounts", accountService.holdersOf(role, level, code));
    }

    @GetMapping("/internal/access")
    public Access access(@RequestParam String issuer, @RequestParam String subject,
                         @RequestParam(required = false) String sid) {
        return accessClient.accessOf(issuer, subject, sid);
    }
}
