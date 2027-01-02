package so.molfr.somlits.audit.svc.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.audit.svc.model.AuditEntryDetail;
import so.molfr.somlits.audit.svc.model.AuditPage;
import so.molfr.somlits.audit.svc.model.AuditQuery;
import so.molfr.somlits.audit.svc.model.ChainStatus;
import so.molfr.somlits.audit.svc.service.ChainService;
import so.molfr.somlits.audit.svc.service.SearchService;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.RegionStates;
import so.molfr.somlits.security.Scope;

/** Read only: entries arrive only through AuditClient. */
@RestController
@RequestMapping("/v1")
public class AuditController {
    private final SearchService searchService;
    private final ChainService chainService;

    public AuditController(SearchService searchService, ChainService chainService) {
        this.searchService = searchService;
        this.chainService = chainService;
    }

    @GetMapping("/audit-entries")
    @PreAuthorize("hasAnyRole('R22','R21','DPO')")
    public AuditPage search(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String recordType,
            @RequestParam(required = false) String recordId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireNational();
        AuditQuery query = new AuditQuery(from, to, recordType, recordId, actorId, action, district, cursor, limit);
        return searchService.search(query);
    }

    @GetMapping("/audit-entries/{id}")
    @PreAuthorize("hasAnyRole('R22','R21','DPO')")
    public AuditEntryDetail one(@PathVariable UUID id) {
        requireNational();
        return searchService.one(id);
    }

    @GetMapping("/audit-chain/status")
    @PreAuthorize("hasAnyRole('R22','R21')")
    public ChainStatus status() {
        return new ChainStatus(chainService.lastSealed(), chainService.lastCheck(), chainService.warnings());
    }

    /** The trail covers the whole country and most entries name no district, so a local role reads none of it. */
    private static void requireNational() {
        for (String role : List.of("R22", "R21", "DPO")) {
            if (Caller.has(role, Scope.NATIONAL, RegionStates.NONE)) {
                return;
            }
        }
        throw new AccessDeniedException("The audit trail needs a national role");
    }
}
