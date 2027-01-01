package so.molfr.somlits.auth.api;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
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
import org.springframework.web.bind.annotation.PutMapping;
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
import so.molfr.somlits.security.Grant;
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
    record PhoneChange(String phone, String code, String pin) {}
    record BulkRequest(Boolean checkOnly, List<StaffRequest> users) {}
    record RowResult(int row, UUID accountId, String staffNumber, String error, String message) {}
    record BulkResult(List<RowResult> rows) {}

    private static final int MAX_ROWS = 200;
    /** Besides R21: auditors read everything, the help desk reads without the national ID. */
    private static final List<String> READERS = List.of("R21", "R22", "R23");

    private final Accounts accounts;
    private final OrgClient org;
    private final Set<String> granterRoles;

    private final StaffAccounts staffAccounts;
    private final StaffNumbers numbers;
    private final ObjectProvider<StaffIssuer> issuer;
    private final SignIn signIn;

    UserController(Accounts accounts, StaffAccounts staffAccounts, StaffNumbers numbers,
                   ObjectProvider<StaffIssuer> issuer, OrgClient org, SignIn signIn,
                   @Value("${somlits.auth.granter-roles:R21}") Set<String> granterRoles) {
        this.accounts = accounts;
        this.staffAccounts = staffAccounts;
        this.numbers = numbers;
        this.issuer = issuer;
        this.org = org;
        this.granterRoles = granterRoles;
        this.signIn = signIn;
    }

    @GetMapping("/me")
    Access me() {
        return Caller.access();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@RequestBody StaffRequest body) {
        requireGranter();
        return save(checkedStaff(body));
    }

    /** One result for each row; a bad row does not stop the others. With checkOnly nothing is saved. */
    @PostMapping("/users/bulk")
    BulkResult bulk(@RequestBody BulkRequest body) {
        requireGranter();
        if (body.users() == null || body.users().isEmpty() || body.users().size() > MAX_ROWS) {
            throw new ApiException("BAD_VALUE", 422, "Give 1 to " + MAX_ROWS + " users");
        }
        Set<String> seen = new HashSet<>();
        List<RowResult> rows = new ArrayList<>();
        for (int i = 0; i < body.users().size(); i++) {
            int row = i + 1;
            try {
                NewStaff staff = checkedStaff(body.users().get(i));
                // A check saves nothing, so rows are also compared with the rows before them.
                if (!seen.add("id:" + staff.nationalId())) {
                    throw new ApiException("NATIONAL_ID_IN_USE", 422, "This national ID is in an earlier row");
                }
                if (!seen.add("phone:" + staff.phone())) {
                    throw new ApiException("PHONE_IN_USE", 422, "This phone is in an earlier row");
                }
                if (!seen.add("sign-in:" + staff.subject())) {
                    throw new ApiException("ACCOUNT_EXISTS", 422, "This sign-in is in an earlier row");
                }
                if (Boolean.TRUE.equals(body.checkOnly())) {
                    staffAccounts.refuseDuplicates(staff);
                    rows.add(new RowResult(row, null, null, null, null));
                } else {
                    Created made = save(staff);
                    rows.add(new RowResult(row, made.accountId(), made.staffNumber(), null, null));
                }
            } catch (ApiException e) {
                rows.add(new RowResult(row, null, null, e.code(), e.getMessage()));
            } catch (AccessDeniedException e) {
                rows.add(new RowResult(row, null, null, "FORBIDDEN", e.getMessage()));
            }
        }
        return new BulkResult(rows);
    }

    private NewStaff checkedStaff(StaffRequest body) {
        if (body == null) throw new ApiException("BAD_VALUE", 422, "The row is empty");
        if (body.roles() == null || body.roles().isEmpty() || body.roles().size() > 20) {
            throw new ApiException("BAD_VALUE", 422, "Give at least one role");
        }
        List<NewRole> roles = new ArrayList<>();
        for (RoleRequest request : body.roles()) roles.add(checked(request));
        StaffIssuer entra = issuer.getIfAvailable();
        if (entra == null) throw new ApiException("STAFF_SIGN_IN_OFF", 503, "Staff sign-in is not configured");
        return new NewStaff(text(body.fullName(), "full name"), text(body.nationalId(), "national ID"),
                SignIn.phone(body.phone()), text(body.office(), "office"), text(body.job(), "job"),
                entra.issuer(), text(body.entraObjectId(), "Entra object ID"), roles);
    }

    private Created save(NewStaff staff) {
        staffAccounts.refuseDuplicates(staff);
        UUID by = Caller.access().accountId();
        String number = numbers.next("staff:" + UUID.nameUUIDFromBytes(staff.subject().getBytes(UTF_8)),
                by.toString());
        return new Created(staffAccounts.create(staff, number, by), number);
    }

    @GetMapping("/users/{id}")
    Details view(@PathVariable UUID id) {
        requireReader();
        List<Scope> scopes = accounts.scopesOf(id);
        if (!mayRead(scopes)) {
            throw new AccessDeniedException("You may not see this account");
        }
        Details details = staffAccounts.view(id);
        return covers("R21", scopes) || covers("R22", scopes) ? details : details.withoutNationalId();
    }

    /** A page holds only the accounts inside the caller's area, so it may be short; follow next to the end. */
    @GetMapping("/users")
    UserPage list(@RequestParam(defaultValue = "") String after) {
        requireReader();
        List<Summary> page = staffAccounts.page(after);
        List<Summary> mine = new ArrayList<>();
        for (Summary summary : page) {
            if (mayRead(accounts.scopesOf(summary.accountId()))) mine.add(summary);
        }
        String next = null;
        if (StaffAccounts.isFullPage(page)) next = page.getLast().staffNumber();
        return new UserPage(mine, next);
    }

    @PutMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @RequestBody StaffRequest body) {
        requireAdminOver(id);
        staffAccounts.update(id, text(body.fullName(), "full name"), text(body.nationalId(), "national ID"),
                SignIn.phone(body.phone()), text(body.office(), "office"), text(body.job(), "job"),
                Caller.access().accountId());
    }

    @PostMapping("/users/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@PathVariable UUID id, @RequestBody SuspendRequest body) {
        requireAdminOver(id);
        accounts.close(id, body.reason(), Caller.access().accountId());
    }

    @PostMapping("/me/phone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePhone(@RequestBody PhoneChange body) {
        signIn.changePhone(Caller.access().accountId(), body.phone(), body.code(), body.pin());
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
        Accounts.Assignment assignment = accounts.assignment(assignmentId);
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

    private static boolean holdsAnyRole(Collection<String> roleCodes) {
        for (Grant grant : Caller.access().grants()) {
            if (roleCodes.contains(grant.roleCode())) return true;
        }
        return false;
    }

    private void requireReader() {
        if (!holdsAnyRole(READERS)) throw new AccessDeniedException("You may not see accounts");
    }

    /** True when any reading role of the caller covers the account. */
    private boolean mayRead(List<Scope> scopes) {
        for (String role : READERS) {
            if (covers(role, scopes)) return true;
        }
        return false;
    }

    private boolean covers(String role, List<Scope> scopes) {
        List<Scope> areas = scopes.isEmpty() ? List.of(Scope.NATIONAL) : scopes;
        for (Scope scope : areas) {
            if (!Caller.has(role, scope, org)) return false;
        }
        return true;
    }

    /** An account with no role has no area, so only a national administrator may act on it. */
    private void requireAdminOver(UUID account) {
        if (!holdsAnyRole(List.of("R21"))) throw new AccessDeniedException("Only R21 may manage accounts");
        List<Scope> scopes = accounts.scopesOf(account);
        if (scopes.isEmpty()) Caller.require("R21", Scope.NATIONAL, org);
        for (Scope scope : scopes) Caller.require("R21", scope, org);
    }

    private void requireNationalForAdminRole(String roleCode) {
        if ("R21".equals(roleCode)) Caller.require("R21", Scope.NATIONAL, org);
    }

    private void requireGranter() {
        if (!holdsAnyRole(granterRoles)) throw new AccessDeniedException("You may not manage roles");
    }

    private void requireCovers(Scope scope) {
        for (String role : granterRoles) {
            if (Caller.has(role, scope, org)) return;
        }
        throw new ApiException("OUT_OF_SCOPE", 403, "That area is outside your own");
    }
}
