package so.molfr.somlits.auth.service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.settings.api.OrgClient;

/** What the signed-in user may do with other people's accounts. */
@Component
public class UserPermissions {
    /** Besides R21: auditors read everything, the help desk reads without the national ID. */
    private static final List<String> READERS = List.of("R21", "R22", "R23");

    private final AccountService accountService;
    private final OrgClient org;
    private final Set<String> granterRoles;

    public UserPermissions(AccountService accountService, OrgClient org,
                           @Value("${somlits.auth.granter-roles:R21}") Set<String> granterRoles) {
        this.accountService = accountService;
        this.org = org;
        this.granterRoles = granterRoles;
    }

    public void requireReader() {
        if (!holdsAnyRole(READERS)) {
            throw new AccessDeniedException("You may not see accounts");
        }
    }

    /** True when any reading role of the caller covers the account. */
    public boolean mayRead(List<Scope> scopes) {
        for (String role : READERS) {
            if (covers(role, scopes)) {
                return true;
            }
        }
        return false;
    }

    public boolean maySeeNationalId(List<Scope> scopes) {
        return covers("R21", scopes) || covers("R22", scopes);
    }

    private boolean covers(String role, List<Scope> scopes) {
        List<Scope> areas = scopes;
        if (scopes.isEmpty()) {
            areas = List.of(Scope.NATIONAL);
        }
        for (Scope scope : areas) {
            if (!Caller.has(role, scope, org)) {
                return false;
            }
        }
        return true;
    }

    /** An account with no role has no area, so only a national administrator may act on it. */
    public void requireAdminOver(UUID accountId) {
        if (!holdsAnyRole(List.of("R21"))) {
            throw new AccessDeniedException("Only R21 may manage accounts");
        }
        List<Scope> scopes = accountService.scopesOf(accountId);
        if (scopes.isEmpty()) {
            Caller.require("R21", Scope.NATIONAL, org);
        }
        for (Scope scope : scopes) {
            Caller.require("R21", scope, org);
        }
    }

    public void requireNationalForAdminRole(String roleCode) {
        if ("R21".equals(roleCode)) {
            Caller.require("R21", Scope.NATIONAL, org);
        }
    }

    public void requireGranter() {
        if (!holdsAnyRole(granterRoles)) {
            throw new AccessDeniedException("You may not manage roles");
        }
    }

    public void requireCovers(Scope scope) {
        for (String role : granterRoles) {
            if (Caller.has(role, scope, org)) {
                return;
            }
        }
        throw new AuthException("OUT_OF_SCOPE", 403, "That area is outside your own");
    }

    private static boolean holdsAnyRole(Collection<String> roleCodes) {
        for (Grant grant : Caller.access().grants()) {
            if (roleCodes.contains(grant.roleCode())) {
                return true;
            }
        }
        return false;
    }
}
