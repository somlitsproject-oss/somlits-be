package so.molfr.somlits.id.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.id.model.IdKind;
import so.molfr.somlits.id.model.IdResponse;
import so.molfr.somlits.id.model.IdScope;
import so.molfr.somlits.id.model.IssueRequest;
import so.molfr.somlits.id.model.IssueResult;
import so.molfr.somlits.id.model.ValidateResponse;
import so.molfr.somlits.id.service.IdService;

/** Only other services issue numbers: /internal needs the internal key, so no user token can. */
@RestController
public class IdController {
    private final IdService idService;

    public IdController(IdService idService) {
        this.idService = idService;
    }

    @PostMapping("/internal/ids")
    public ResponseEntity<IdResponse> issue(
            @RequestHeader(value = "Idempotency-Key", required = false) String requestKey,
            @RequestBody IssueRequest request) {
        IdKind kind = idService.findKind(request.getKind());
        IdScope scope = new IdScope(request.getRegion(), request.getDistrict(), request.getCountry());
        IssueResult result = idService.issue(kind, scope, requestKey, request.getIssuedBy());

        // 201 for a new number, 200 when the same request key was sent again.
        HttpStatus status = HttpStatus.OK;
        if (result.isCreated()) {
            status = HttpStatus.CREATED;
        }
        IdResponse response = new IdResponse(kind.name(), result.getValue());
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/v1/ids/validate")
    public ValidateResponse validate(@RequestParam String kind, @RequestParam String value) {
        IdKind idKind = idService.findKind(kind);
        boolean valid = idService.isValid(idKind, value);
        return new ValidateResponse(idKind.name(), value, valid);
    }
}
