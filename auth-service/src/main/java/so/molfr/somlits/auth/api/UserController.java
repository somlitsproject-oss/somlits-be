package so.molfr.somlits.auth.api;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.app.Accounts;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;

@RestController
@RequestMapping("/v1")
class UserController {
    record RoleRequest(String roleCode, ScopeLevel scopeLevel, String scopeCode, Instant validTo) {}
    record SuspendRequest(String reason) {}

    private final Accounts accounts;
    private final OrgClient org;
    private final Set<String> granterRoles;

    UserController(Accounts accounts, OrgClient org,
                   @Value("${somlits.auth.granter-roles:R21}") Set<String> granterRoles) {
        this.accounts = accounts;
        this.org = org;
        this.granterRoles = granterRoles;
    }

    @GetMapping("/me")
    Access me() {
        return Caller.access();
    }

    @PostMapping("/users/{id}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> grant(@PathVariable UUID id, @RequestBody RoleRequest body) {
        requireGranter();
        String code = body.scopeLevel() == ScopeLevel.NATIONAL ? "ALL" : body.scopeCode();
        if (body.scopeLevel() == null || code == null) {
            throw new ApiException("BAD_VALUE", 422, "Give the area of the role");
        }
        Scope scope = new Scope(body.scopeLevel(), code);
        requireCovers(scope);
        return Map.of("assignmentId", accounts.grantRole(id, body.roleCode(), scope, body.validTo(),
                Caller.access().accountId()));
    }

    @DeleteMapping("/users/{id}/roles/{assignmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id, @PathVariable UUID assignmentId) {
        requireGranter();
        var assignment = accounts.assignment(assignmentId);
        if (!assignment.accountId().equals(id)) throw new ApiException("NOT_FOUND", 404, "No such role assignment");
        requireCovers(assignment.scope());
        accounts.revokeRole(assignmentId, Caller.access().accountId());
    }

    @PostMapping("/users/{id}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void suspend(@PathVariable UUID id, @RequestBody SuspendRequest body) {
        if (Caller.access().grants().stream().noneMatch(g -> g.roleCode().equals("R21"))) {
            throw new AccessDeniedException("Only R21 may suspend");
        }
        accounts.scopesOf(id).forEach(scope -> Caller.require("R21", scope, org::stateOfRegion));
        accounts.suspend(id, body.reason(), Caller.access().accountId());
    }

    private void requireGranter() {
        if (Caller.access().grants().stream().noneMatch(g -> granterRoles.contains(g.roleCode()))) {
            throw new AccessDeniedException("You may not manage roles");
        }
    }

    private void requireCovers(Scope scope) {
        if (granterRoles.stream().noneMatch(r -> Caller.has(r, scope, org::stateOfRegion))) {
            throw new ApiException("OUT_OF_SCOPE", 403, "That area is outside your own");
        }
    }
}
