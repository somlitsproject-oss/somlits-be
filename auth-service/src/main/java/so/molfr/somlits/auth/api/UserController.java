package so.molfr.somlits.auth.api;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.app.Accounts;
import so.molfr.somlits.auth.app.SignIn;
import so.molfr.somlits.auth.app.StaffAccounts;
import so.molfr.somlits.auth.app.StaffAccounts.Details;
import so.molfr.somlits.auth.app.StaffAccounts.NewRole;
import so.molfr.somlits.auth.app.StaffAccounts.NewStaff;
import so.molfr.somlits.auth.app.StaffAccounts.Summary;
import so.molfr.somlits.auth.app.StaffNumbers;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.platform.StaffIssuer;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.OrgClient;

@RestController
@RequestMapping("/v1")
class UserController {
    record RoleRequest(String roleCode, ScopeLevel scopeLevel, String scopeCode, Instant validTo, Boolean acting) {}
    record StaffRequest(String fullName, String nationalId, String phone, String office, String job,
                        String entraObjectId, List<RoleRequest> roles) {}
    record Created(UUID accountId, String staffNumber) {}
    record UserPage(List<Summary> items, String next) {}
    record SuspendRequest(String reason) {}

    private final Accounts accounts;
    private final OrgClient org;
    private final Set<String> granterRoles;

    private final StaffAccounts staffAccounts;
    private final StaffNumbers numbers;
    private final ObjectProvider<StaffIssuer> issuer;

    UserController(Accounts accounts, StaffAccounts staffAccounts, StaffNumbers numbers,
                   ObjectProvider<StaffIssuer> issuer, OrgClient org,
                   @Value("${somlits.auth.granter-roles:R21}") Set<String> granterRoles) {
        this.accounts = accounts;
        this.staffAccounts = staffAccounts;
        this.numbers = numbers;
        this.issuer = issuer;
        this.org = org;
        this.granterRoles = granterRoles;
    }

    @GetMapping("/me")
    Access me() {
        return Caller.access();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@RequestBody StaffRequest body) {
        requireGranter();
        if (body.roles() == null || body.roles().isEmpty() || body.roles().size() > 20) {
            throw new ApiException("BAD_VALUE", 422, "Give at least one role");
        }
        var roles = body.roles().stream().map(this::checked).toList();
        StaffIssuer entra = issuer.getIfAvailable();
        if (entra == null) throw new ApiException("STAFF_SIGN_IN_OFF", 503, "Staff sign-in is not configured");
        var staff = new NewStaff(text(body.fullName(), "full name"), text(body.nationalId(), "national ID"),
                SignIn.phone(body.phone()), text(body.office(), "office"), text(body.job(), "job"),
                entra.issuer(), text(body.entraObjectId(), "Entra object ID"), roles);
        staffAccounts.refuseDuplicates(staff);
        UUID by = Caller.access().accountId();
        String number = numbers.next("staff:" + UUID.nameUUIDFromBytes(staff.subject().getBytes(UTF_8)),
                by.toString());
        return new Created(staffAccounts.create(staff, number, by), number);
    }

    @GetMapping("/users/{id}")
    Details view(@PathVariable UUID id) {
        requireAdminOver(id);
        return staffAccounts.view(id);
    }

    /** A page holds only the accounts inside the caller's area, so it may be short; follow next to the end. */
    @GetMapping("/users")
    UserPage list(@RequestParam(defaultValue = "") String after) {
        requireGranter();
        var page = staffAccounts.page(after);
        var mine = page.stream().filter(s -> covers(accounts.scopesOf(s.accountId()))).toList();
        return new UserPage(mine, StaffAccounts.isFullPage(page) ? page.getLast().staffNumber() : null);
    }

    @PostMapping("/users/{id}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> grant(@PathVariable UUID id, @RequestBody RoleRequest body) {
        requireGranter();
        NewRole role = checked(body);
        return Map.of("assignmentId", accounts.grantRole(id, role.roleCode(), role.scope(), role.validTo(),
                role.acting(), Caller.access().accountId()));
    }

    /** The role as asked for, once the caller is known to be allowed to give it. */
    private NewRole checked(RoleRequest body) {
        String code = body.scopeLevel() == ScopeLevel.NATIONAL ? "ALL" : body.scopeCode();
        if (body.scopeLevel() == null || code == null) {
            throw new ApiException("BAD_VALUE", 422, "Give the area of the role");
        }
        Scope scope = new Scope(body.scopeLevel(), code);
        Accounts.requireArea(scope);
        requireCovers(scope);
        requireNationalForAdminRole(body.roleCode());
        return new NewRole(body.roleCode(), scope, body.validTo(), Boolean.TRUE.equals(body.acting()));
    }

    private static String text(String value, String name) {
        if (value == null || value.isBlank() || value.length() > 200) {
            throw new ApiException("BAD_VALUE", 422, "Give the " + name + ", up to 200 characters");
        }
        return value.strip();
    }

    @DeleteMapping("/users/{id}/roles/{assignmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id, @PathVariable UUID assignmentId) {
        requireGranter();
        var assignment = accounts.assignment(assignmentId);
        if (!assignment.accountId().equals(id)) throw new ApiException("NOT_FOUND", 404, "No such role assignment");
        requireCovers(assignment.scope());
        requireNationalForAdminRole(assignment.roleCode());
        accounts.revokeRole(assignmentId, Caller.access().accountId());
    }

    @PostMapping("/users/{id}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void suspend(@PathVariable UUID id, @RequestBody SuspendRequest body) {
        requireAdminOver(id);
        accounts.suspend(id, body.reason(), Caller.access().accountId());
    }

    @PostMapping("/users/{id}/unsuspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsuspend(@PathVariable UUID id, @RequestBody SuspendRequest body) {
        requireAdminOver(id);
        accounts.unsuspend(id, body.reason(), Caller.access().accountId());
    }

    private boolean covers(List<Scope> scopes) {
        var areas = scopes.isEmpty() ? List.of(Scope.NATIONAL) : scopes;
        return areas.stream().allMatch(scope -> Caller.has("R21", scope, org::stateOfRegion));
    }

    /** An account with no role has no area, so only a national administrator may act on it. */
    private void requireAdminOver(UUID account) {
        if (Caller.access().grants().stream().noneMatch(g -> g.roleCode().equals("R21"))) {
            throw new AccessDeniedException("Only R21 may manage accounts");
        }
        var scopes = accounts.scopesOf(account);
        if (scopes.isEmpty()) Caller.require("R21", Scope.NATIONAL, org::stateOfRegion);
        scopes.forEach(scope -> Caller.require("R21", scope, org::stateOfRegion));
    }

    private void requireNationalForAdminRole(String roleCode) {
        if ("R21".equals(roleCode)) Caller.require("R21", Scope.NATIONAL, org::stateOfRegion);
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
