package so.molfr.somlits.auth.api;

import java.time.Instant;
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
import so.molfr.somlits.auth.app.Accounts;
import so.molfr.somlits.auth.app.SignIn;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** The registry looks after owner and keeper accounts here; /internal needs the internal key. */
@RestController
class InternalAccountController {
    record PinAccountRequest(UUID personRef, String phone, AccountKind kind) {}
    record AccountResponse(UUID accountId) {}
    record RegistryRole(String roleCode, ScopeLevel scopeLevel, String scopeCode) {}
    record EndDate(Instant validUntil) {}
    record Reason(String reason) {}
    record CheckedPhone(String phone, String code) {}

    /** Owner and keeper. Transporters and the rest are not given by the registry. */
    private static final Set<String> REGISTRY_ROLES = Set.of("R01", "R01A");

    private final Accounts accounts;
    private final SignIn signIn;

    InternalAccountController(Accounts accounts, SignIn signIn) {
        this.accounts = accounts;
        this.signIn = signIn;
    }

    @PostMapping("/internal/accounts")
    ResponseEntity<AccountResponse> create(@RequestBody PinAccountRequest body) {
        if (body.personRef() == null || body.kind() == null || body.kind() == AccountKind.STAFF) {
            throw new ApiException("BAD_VALUE", 422, "Give personRef, phone and kind OWNER or KEEPER");
        }
        Accounts.Found found = accounts.findOrCreatePinAccount(body.personRef(), body.phone(), body.kind());
        return ResponseEntity.status(found.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new AccountResponse(found.accountId()));
    }

    @PostMapping("/internal/accounts/{id}/roles")
    Map<String, UUID> grant(@PathVariable UUID id, @RequestBody RegistryRole body) {
        if (body.roleCode() == null || !REGISTRY_ROLES.contains(body.roleCode())) {
            throw new ApiException("ROLE_NOT_ALLOWED", 422, "The registry gives R01 and R01A only");
        }
        if (body.scopeLevel() == null || body.scopeCode() == null) {
            throw new ApiException("BAD_VALUE", 422, "Give the area of the role");
        }
        Scope scope = new Scope(body.scopeLevel(), body.scopeCode());
        return Map.of("assignmentId", accounts.grantRegistryRole(id, body.roleCode(), scope));
    }

    @PutMapping("/internal/accounts/{id}/end-date")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void endDate(@PathVariable UUID id, @RequestBody EndDate body) {
        accounts.setEndDate(id, body.validUntil());
    }

    @PostMapping("/internal/accounts/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@PathVariable UUID id, @RequestBody Reason body) {
        accounts.closePinAccount(id, body.reason());
    }

    /** Only after a field officer has checked the person's identity; the registry records that. */
    @PostMapping("/internal/accounts/{id}/phone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void phone(@PathVariable UUID id, @RequestBody CheckedPhone body) {
        signIn.changePhoneAfterIdentityCheck(id, body.phone(), body.code());
    }
}
