package so.molfr.somlits.id.api;

import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.id.app.IssueId;
import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdScope;
import so.molfr.somlits.security.Caller;

/** Internal API. Never publish it on the public gateway. */
@RestController
@RequestMapping("/v1/ids")
class IdController {
    record IssueRequest(String kind, String region, String district, String country) {}
    record IdResponse(String kind, String value) {}
    record Validity(String kind, String value, boolean valid) {}

    private final IssueId issueId;

    IdController(IssueId issueId) { this.issueId = issueId; }

    @PostMapping
    ResponseEntity<IdResponse> issue(@RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody IssueRequest body) {
        var access = Caller.access();
        // Owners and keepers have no role; only staff may use up numbers.
        if (access.grants().isEmpty()) throw new AccessDeniedException("Only staff may issue numbers");
        IdKind kind = kind(body.kind());
        var result = issueId.issueResult(kind, new IdScope(body.region(), body.district(), body.country()),
                key, access.accountId().toString());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new IdResponse(kind.name(), result.value()));
    }

    @GetMapping("/validate")
    Validity validate(@RequestParam String kind, @RequestParam String value) {
        IdKind k = kind(kind);
        return new Validity(k.name(), value, k.isValid(value));
    }

    private static IdKind kind(String name) {
        return Arrays.stream(IdKind.values()).filter(k -> k.name().equals(name)).findFirst()
                .orElseThrow(() -> new ApiException("UNKNOWN_KIND", 400, "Kind is not in the list"));
    }
}
