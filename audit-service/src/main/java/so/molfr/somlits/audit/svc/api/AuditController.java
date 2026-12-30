package so.molfr.somlits.audit.svc.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.audit.svc.app.ChainService;
import so.molfr.somlits.audit.svc.app.SearchEntries;

/** Read only: entries arrive only through AuditClient. */
@RestController
@RequestMapping("/v1")
class AuditController {
    record Status(long lastSealed, ChainService.Check lastCheck, List<String> warnings) {}

    private final SearchEntries search;
    private final ChainService chain;

    AuditController(SearchEntries search, ChainService chain) {
        this.search = search;
        this.chain = chain;
    }

    @GetMapping("/audit-entries")
    @PreAuthorize("hasAnyRole('R22','R21','DPO')")
    SearchEntries.Page search(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                              @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
                              @RequestParam(required = false) String recordType,
                              @RequestParam(required = false) String recordId,
                              @RequestParam(required = false) UUID actorId,
                              @RequestParam(required = false) String action,
                              @RequestParam(required = false) String district,
                              @RequestParam(required = false) String cursor,
                              @RequestParam(required = false) Integer limit) {
        return search.search(new SearchEntries.Query(from, to, recordType, recordId, actorId, action, district,
                cursor, limit));
    }

    @GetMapping("/audit-entries/{id}")
    @PreAuthorize("hasAnyRole('R22','R21','DPO')")
    SearchEntries.Detail one(@PathVariable UUID id) {
        return search.one(id);
    }

    @GetMapping("/audit-chain/status")
    @PreAuthorize("hasAnyRole('R22','R21')")
    Status status() {
        return new Status(chain.lastSealed(), chain.lastCheck(), chain.warnings());
    }
}
