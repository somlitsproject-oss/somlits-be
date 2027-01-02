package so.molfr.somlits.auth.service;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import so.molfr.somlits.auth.client.StaffNumbers;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.BulkRequest;
import so.molfr.somlits.auth.model.BulkResponse;
import so.molfr.somlits.auth.model.BulkRowResult;
import so.molfr.somlits.auth.model.CreatedStaffResponse;
import so.molfr.somlits.auth.model.NewRole;
import so.molfr.somlits.auth.model.NewStaff;
import so.molfr.somlits.auth.model.RoleAssignment;
import so.molfr.somlits.auth.model.RoleRequest;
import so.molfr.somlits.auth.model.StaffDetails;
import so.molfr.somlits.auth.model.StaffRequest;
import so.molfr.somlits.auth.model.StaffSummary;
import so.molfr.somlits.auth.model.UserPageResponse;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.platform.StaffIssuer;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** User management by a signed-in administrator. Every method checks permission first. */
@Service
public class UserService {
    private static final int MAX_ROWS = 200;
    private static final int MAX_ROLES = 20;

    private final UserPermissions permissions;
    private final AccountService accountService;
    private final StaffAccountService staffAccountService;
    private final StaffNumbers staffNumbers;
    private final ObjectProvider<StaffIssuer> staffIssuer;

    public UserService(UserPermissions permissions, AccountService accountService,
                       StaffAccountService staffAccountService, StaffNumbers staffNumbers,
                       ObjectProvider<StaffIssuer> staffIssuer) {
        this.permissions = permissions;
        this.accountService = accountService;
        this.staffAccountService = staffAccountService;
        this.staffNumbers = staffNumbers;
        this.staffIssuer = staffIssuer;
    }

    public CreatedStaffResponse create(StaffRequest request) {
        permissions.requireGranter();
        NewStaff staff = checkStaff(request, false);
        return save(staff);
    }

    /** One result for each row; a bad row does not stop the others. With checkOnly nothing is saved. */
    public BulkResponse createMany(BulkRequest request) {
        permissions.requireGranter();
        List<StaffRequest> users = request.getUsers();
        if (users == null || users.isEmpty() || users.size() > MAX_ROWS) {
            throw new AuthException("BAD_VALUE", 422, "Give 1 to " + MAX_ROWS + " users");
        }
        boolean checkOnly = Boolean.TRUE.equals(request.getCheckOnly());
        Set<String> seen = new HashSet<>();
        List<BulkRowResult> results = new ArrayList<>();
        for (int i = 0; i < users.size(); i++) {
            int row = i + 1;
            try {
                results.add(createRow(row, users.get(i), checkOnly, seen));
            } catch (ApiException e) {   // includes AuthException
                results.add(new BulkRowResult(row, null, null, e.code(), e.getMessage()));
            } catch (AccessDeniedException e) {
                results.add(new BulkRowResult(row, null, null, "FORBIDDEN", e.getMessage()));
            }
        }
        return new BulkResponse(results);
    }

    private BulkRowResult createRow(int row, StaffRequest request, boolean checkOnly, Set<String> seen) {
        NewStaff staff = checkStaff(request, false);
        // A check saves nothing, so rows are also compared with the rows before them.
        // seen.add() returns false when the value is already in the set.
        if (!seen.add("id:" + staff.getNationalId())) {
            throw new AuthException("NATIONAL_ID_IN_USE", 422, "This national ID is in an earlier row");
        }
        if (!seen.add("phone:" + staff.getPhone())) {
            throw new AuthException("PHONE_IN_USE", 422, "This phone is in an earlier row");
        }
        if (!seen.add("sign-in:" + staff.getSubject())) {
            throw new AuthException("ACCOUNT_EXISTS", 422, "This sign-in is in an earlier row");
        }
        if (checkOnly) {
            staffAccountService.refuseDuplicates(staff);
            return new BulkRowResult(row, null, null, null, null);
        }
        CreatedStaffResponse created = save(staff);
        return new BulkRowResult(row, created.getAccountId(), created.getStaffNumber(), null, null);
    }

    public StaffDetails view(UUID accountId) {
        permissions.requireReader();
        List<Scope> scopes = accountService.scopesOf(accountId);
        if (!permissions.mayRead(scopes)) {
            throw new AccessDeniedException("You may not see this account");
        }
        StaffDetails details = staffAccountService.view(accountId);
        if (permissions.maySeeNationalId(scopes)) {
            return details;
        }
        return details.withoutNationalId();
    }

    /** A page holds only the accounts inside the caller's area, so it may be short; follow next to the end. */
    public UserPageResponse list(String after) {
        permissions.requireReader();
        List<StaffSummary> page = staffAccountService.page(after);
        List<StaffSummary> visible = new ArrayList<>();
        for (StaffSummary summary : page) {
            if (permissions.mayRead(accountService.scopesOf(summary.getAccountId()))) {
                visible.add(summary);
            }
        }
        String next = null;
        if (staffAccountService.isFullPage(page)) {
            next = page.get(page.size() - 1).getStaffNumber();
        }
        return new UserPageResponse(visible, next);
    }

    public void update(UUID accountId, StaffRequest request) {
        permissions.requireAdminOver(accountId);
        staffAccountService.update(accountId,
                InputRules.text(request.getFullName(), "full name"),
                InputRules.text(request.getNationalId(), "national ID"),
                InputRules.phone(request.getPhone()),
                InputRules.text(request.getOffice(), "office"),
                InputRules.text(request.getJob(), "job"),
                callerId());
    }

    public void close(UUID accountId, String reason) {
        permissions.requireAdminOver(accountId);
        accountService.close(accountId, reason, callerId());
    }

    public void suspend(UUID accountId, String reason) {
        permissions.requireAdminOver(accountId);
        accountService.suspend(accountId, reason, callerId());
    }

    public void unsuspend(UUID accountId, String reason) {
        permissions.requireAdminOver(accountId);
        accountService.unsuspend(accountId, reason, callerId());
    }

    /** Returns the new assignment id. */
    public UUID grantRole(UUID accountId, RoleRequest request) {
        permissions.requireGranter();
        NewRole role = checkRole(request, false);
        return accountService.grantRole(accountId, role.getRoleCode(), role.getScope(), role.getValidTo(),
                role.isActing(), callerId());
    }

    public void revokeRole(UUID accountId, UUID assignmentId) {
        permissions.requireGranter();
        RoleAssignment assignment = accountService.assignment(assignmentId);
        if (!assignment.getAccountId().equals(accountId)) {
            throw new AuthException("NOT_FOUND", 404, "No such role assignment");
        }
        permissions.requireCovers(assignment.getScope());
        permissions.requireNationalForAdminRole(assignment.getRoleCode());
        accountService.revokeRole(assignmentId, callerId());
    }

    /** With asRequest the caller asks for the roles and does not give them. */
    NewStaff checkStaff(StaffRequest request, boolean asRequest) {
        if (request == null) {
            throw new AuthException("BAD_VALUE", 422, "The row is empty");
        }
        List<RoleRequest> requested = request.getRoles();
        if (requested == null || requested.isEmpty() || requested.size() > MAX_ROLES) {
            throw new AuthException("BAD_VALUE", 422, "Give at least one role");
        }
        List<NewRole> roles = new ArrayList<>();
        for (RoleRequest role : requested) {
            roles.add(checkRole(role, asRequest));
        }
        NewStaff staff = toStaff(request, roles);
        if (asRequest) {
            requireGrantable(staff);
        }
        return staff;
    }

    /** A request that was checked when it was made, now approved. */
    NewStaff approvedStaff(StaffRequest request) {
        List<NewRole> roles = new ArrayList<>();
        for (RoleRequest role : request.getRoles()) {
            roles.add(toRole(role));
        }
        return toStaff(request, roles);
    }

    /** Refuses now what would be refused when the roles are given. */
    void requireGrantable(NewStaff staff) {
        List<String> codes = new ArrayList<>();
        for (NewRole role : staff.getRoles()) {
            accountService.requireGrantable(role.getRoleCode(), role.getScope(), role.getValidTo(), role.isActing());
            codes.add(role.getRoleCode());
        }
        accountService.requireNoConflictAmong(codes);
    }

    private NewStaff toStaff(StaffRequest request, List<NewRole> roles) {
        StaffIssuer entra = staffIssuer.getIfAvailable();
        if (entra == null) {
            throw new AuthException("STAFF_SIGN_IN_OFF", 503, "Staff sign-in is not configured");
        }
        return new NewStaff(
                InputRules.text(request.getFullName(), "full name"),
                InputRules.text(request.getNationalId(), "national ID"),
                InputRules.phone(request.getPhone()),
                InputRules.text(request.getOffice(), "office"),
                InputRules.text(request.getJob(), "job"),
                entra.issuer(),
                InputRules.text(request.getEntraObjectId(), "Entra object ID"),
                roles);
    }

    /** The role as asked for, once the caller is known to be allowed to give it or ask for it. */
    private NewRole checkRole(RoleRequest request, boolean asRequest) {
        NewRole role = toRole(request);
        InputRules.requireArea(role.getScope());
        if (asRequest) {
            permissions.requireMayAskFor(role.getRoleCode(), role.getScope());
        } else {
            permissions.requireCovers(role.getScope());
            permissions.requireNationalForAdminRole(role.getRoleCode());
        }
        return role;
    }

    private static NewRole toRole(RoleRequest request) {
        String code = request.getScopeCode();
        if (request.getScopeLevel() == ScopeLevel.NATIONAL) {
            code = "ALL";
        }
        if (request.getScopeLevel() == null || code == null) {
            throw new AuthException("BAD_VALUE", 422, "Give the area of the role");
        }
        Scope scope = new Scope(request.getScopeLevel(), code);
        boolean acting = Boolean.TRUE.equals(request.getActing());
        return new NewRole(request.getRoleCode(), scope, request.getValidTo(), acting);
    }

    private CreatedStaffResponse save(NewStaff staff) {
        staffAccountService.refuseDuplicates(staff);
        UUID by = callerId();
        // The same sign-in always asks with the same key, so a retry gets the same number.
        String requestKey = "staff:" + UUID.nameUUIDFromBytes(staff.getSubject().getBytes(UTF_8));
        String staffNumber = staffNumbers.next(requestKey, by.toString());
        UUID accountId = staffAccountService.create(staff, staffNumber, by);
        return new CreatedStaffResponse(accountId, staffNumber);
    }

    private static UUID callerId() {
        return Caller.access().accountId();
    }
}
