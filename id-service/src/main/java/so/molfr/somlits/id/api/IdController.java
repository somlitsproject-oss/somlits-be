package so.molfr.somlits.id.api;

import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.id.app.IssueId;
import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdScope;

/** Only other services issue numbers: /internal needs the internal key, so no user token can. */
@RestController
class IdController {
    record IssueRequest(String kind, String region, String district, String country, String issuedBy) {}
    record IdResponse(String kind, String value) {}
    record Validity(String kind, String value, boolean valid) {}

    private final IssueId issueId;

    IdController(IssueId issueId) { this.issueId = issueId; }

    @PostMapping("/internal/ids")
    ResponseEntity<IdResponse> issue(@RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody IssueRequest body) {
        String by = body.issuedBy();
        if (by == null || by.isBlank() || by.length() > 200) {
            throw new ApiException("MISSING_ACTOR", 400, "issuedBy must say who the number is for, 1 to 200 characters");
        }
        IdKind kind = kind(body.kind());
        var result = issueId.issueResult(kind, new IdScope(body.region(), body.district(), body.country()),
                key, by);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new IdResponse(kind.name(), result.value()));
    }

    @GetMapping("/v1/ids/validate")
    Validity validate(@RequestParam String kind, @RequestParam String value) {
        IdKind k = kind(kind);
        return new Validity(k.name(), value, k.isValid(value));
    }

    private static IdKind kind(String name) {
        return Arrays.stream(IdKind.values()).filter(k -> k.name().equals(name)).findFirst()
                .orElseThrow(() -> new ApiException("UNKNOWN_KIND", 400, "Kind is not in the list"));
    }
}
