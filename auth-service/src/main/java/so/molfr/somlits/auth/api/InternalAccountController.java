package so.molfr.somlits.auth.api;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.app.Accounts;
import so.molfr.somlits.common.ApiException;

/** The registry asks for an owner or keeper account here; /internal needs the internal key. */
@RestController
class InternalAccountController {
    record PinAccountRequest(UUID personRef, String phone, AccountKind kind) {}
    record AccountResponse(UUID accountId) {}

    private final Accounts accounts;

    InternalAccountController(Accounts accounts) { this.accounts = accounts; }

    @PostMapping("/internal/accounts")
    ResponseEntity<AccountResponse> create(@RequestBody PinAccountRequest body) {
        if (body.personRef() == null || body.kind() == null || body.kind() == AccountKind.STAFF) {
            throw new ApiException("BAD_VALUE", 422, "Give personRef, phone and kind OWNER or KEEPER");
        }
        var found = accounts.findOrCreatePinAccount(body.personRef(), body.phone(), body.kind());
        return ResponseEntity.status(found.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new AccountResponse(found.accountId()));
    }
}
