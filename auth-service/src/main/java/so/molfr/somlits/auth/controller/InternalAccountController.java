package so.molfr.somlits.auth.controller;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.AccountKind;
import so.molfr.somlits.auth.model.AccountResponse;
import so.molfr.somlits.auth.model.CheckedPhoneRequest;
import so.molfr.somlits.auth.model.EndDateRequest;
import so.molfr.somlits.auth.model.FoundAccount;
import so.molfr.somlits.auth.model.PinAccountRequest;
import so.molfr.somlits.auth.model.ReasonRequest;
import so.molfr.somlits.auth.model.RegistryRoleRequest;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.auth.service.SignInService;
import so.molfr.somlits.security.Scope;

/** The registry looks after owner and keeper accounts here; /internal needs the internal key. */
@RestController
public class InternalAccountController {
    /** Owner and keeper. Transporters and the rest are not given by the registry. */
    private static final Set<String> REGISTRY_ROLES = Set.of("R01", "R01A");

    private final AccountService accountService;
    private final SignInService signInService;

    public InternalAccountController(AccountService accountService, SignInService signInService) {
        this.accountService = accountService;
        this.signInService = signInService;
    }

    @PostMapping("/internal/accounts")
    public ResponseEntity<AccountResponse> create(@RequestBody PinAccountRequest request) {
        if (request.getPersonRef() == null || request.getKind() == null || request.getKind() == AccountKind.STAFF) {
            throw new AuthException("BAD_VALUE", 422, "Give personRef, phone and kind OWNER or KEEPER");
        }
        FoundAccount found = accountService.findOrCreatePinAccount(request.getPersonRef(), request.getPhone(),
                request.getKind());
        // 201 for a new account, 200 when it already existed.
        HttpStatus status = HttpStatus.OK;
        if (found.isCreated()) {
            status = HttpStatus.CREATED;
        }
        return ResponseEntity.status(status).body(new AccountResponse(found.getAccountId()));
    }

    @PostMapping("/internal/accounts/{id}/roles")
    public Map<String, UUID> grant(@PathVariable UUID id, @RequestBody RegistryRoleRequest request) {
        if (request.getRoleCode() == null || !REGISTRY_ROLES.contains(request.getRoleCode())) {
            throw new AuthException("ROLE_NOT_ALLOWED", 422, "The registry gives R01 and R01A only");
        }
        if (request.getScopeLevel() == null || request.getScopeCode() == null) {
            throw new AuthException("BAD_VALUE", 422, "Give the area of the role");
        }
        Scope scope = new Scope(request.getScopeLevel(), request.getScopeCode());
        UUID assignmentId = accountService.grantRegistryRole(id, request.getRoleCode(), scope);
        return Map.of("assignmentId", assignmentId);
    }

    @PutMapping("/internal/accounts/{id}/end-date")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setEndDate(@PathVariable UUID id, @RequestBody EndDateRequest request) {
        accountService.setEndDate(id, request.getValidUntil());
    }

    @PostMapping("/internal/accounts/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID id, @RequestBody ReasonRequest request) {
        accountService.closePinAccount(id, request.getReason());
    }

    /** Only after a field officer has checked the person's identity; the registry records that. */
    @PostMapping("/internal/accounts/{id}/phone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePhone(@PathVariable UUID id, @RequestBody CheckedPhoneRequest request) {
        signInService.changePhoneAfterIdentityCheck(id, request.getPhone(), request.getCode());
    }
}
