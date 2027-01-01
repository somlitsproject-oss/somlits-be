package so.molfr.somlits.settings.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Optional;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.RegionStates;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.app.CodeListService;
import so.molfr.somlits.settings.app.OrgService;
import so.molfr.somlits.settings.app.SettingsService;

@RestController
@RequestMapping("/v1")
class SettingsController {
    private static final String NATIONAL_ADMIN = "@adminCheck.national()";

    record ChangeRequest(String scopeLevel, String scopeCode, String value, String reason) {}
    record ItemRequest(String labelSo, String labelEn, String labelAr, Boolean active, String reason) {}
    record OfficeRequest(String name, String level, String orgUnitCode, String contact) {}
    record AssignRequest(UUID officeId, String reason) {}
    record RemoveRequest(String scopeLevel, String scopeCode, String reason) {}
    record ActiveRequest(Boolean active, String reason) {}

    private final SettingsService settings;
    private final OrgService org;
    private final CodeListService codeLists;

    SettingsController(SettingsService settings, OrgService org, CodeListService codeLists) {
        this.settings = settings;
        this.org = org;
        this.codeLists = codeLists;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('R21')")
    List<SettingsService.Setting> all() {
        return settings.all();
    }

    /** If-Match is the version you read; 0 when the area has no value yet. */
    @PutMapping("/settings/{key}")
    @PreAuthorize(NATIONAL_ADMIN) // MoLFR decides, even for one district's switch (FR-UR-06, FR-UR-76)
    SettingsService.Value change(@PathVariable String key, @RequestHeader("If-Match") int version,
                                 @RequestBody ChangeRequest body) {
        return settings.change(key, scope(body.scopeLevel(), body.scopeCode()), body.value(), body.reason(), version,
                Caller.access().accountId());
    }

    /** Takes a value away, so the wider area's value (or the default) applies again. */
    @PostMapping("/settings/{key}/remove")
    @PreAuthorize(NATIONAL_ADMIN)
    void remove(@PathVariable String key, @RequestHeader("If-Match") int version, @RequestBody RemoveRequest body) {
        settings.remove(key, scope(body.scopeLevel(), body.scopeCode()), body.reason(), version);
    }

    @GetMapping("/settings/{key}/history")
    @PreAuthorize("hasAnyRole('R21','R22')")
    List<SettingsService.History> history(@PathVariable String key) {
        // An area administrator sees what applies to their area: its own values and those above and below (FR-UR-93).
        List<Grant> adminGrants = new ArrayList<>();
        for (Grant grant : Caller.access().grants()) {
            if (grant.roleCode().equals("R21") || grant.roleCode().equals("R22")) adminGrants.add(grant);
        }
        // Each region is looked up once for the whole list.
        Map<String, Optional<String>> states = new HashMap<>();
        RegionStates stateOf = region -> {
            if (!states.containsKey(region)) states.put(region, org.stateOfRegion(region));
            return states.get(region);
        };
        List<SettingsService.History> visible = new ArrayList<>();
        for (SettingsService.History entry : settings.history(key)) {
            Scope row = new Scope(ScopeLevel.valueOf(entry.scopeLevel()), entry.scopeCode());
            for (Grant grant : adminGrants) {
                if (grant.scope().covers(row, stateOf) || row.covers(grant.scope(), stateOf)) {
                    visible.add(entry);
                    break;
                }
            }
        }
        return visible;
    }

    @GetMapping("/code-lists/{name}")
    List<CodeListClient.CodeItem> items(@PathVariable String name, @RequestParam(required = false) Long since) {
        return since == null ? codeLists.activeItems(name) : codeLists.changesSince(name, since);
    }

    @PutMapping("/code-lists/{name}/items/{code}")
    @PreAuthorize(NATIONAL_ADMIN)
    void saveItem(@PathVariable String name, @PathVariable String code, @RequestBody ItemRequest body) {
        codeLists.save(name, code, body.labelSo(), body.labelEn(), body.labelAr(),
                body.active() == null || body.active(), body.reason());
    }

    @GetMapping("/org-units")
    Map<String, Object> orgUnits() {
        return Map.of("units", org.units(), "offices", org.offices());
    }

    @PostMapping("/org-units")
    @PreAuthorize(NATIONAL_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    void addUnits(@RequestBody List<OrgService.OrgUnit> units) {
        org.addUnits(units);
    }

    @PostMapping("/offices")
    @PreAuthorize(NATIONAL_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> addOffice(@RequestBody OfficeRequest body) {
        return Map.of("officeId", org.addOffice(body.name(), body.level(), body.orgUnitCode(), body.contact()));
    }

    @PutMapping("/org-units/{district}/office")
    @PreAuthorize(NATIONAL_ADMIN)
    void assign(@PathVariable String district, @RequestBody AssignRequest body) {
        org.assignOffice(district, body.officeId(), body.reason());
    }

    @PutMapping("/offices/{officeId}/active")
    @PreAuthorize(NATIONAL_ADMIN)
    void officeActive(@PathVariable UUID officeId, @RequestBody ActiveRequest body) {
        org.setOfficeActive(officeId, active(body.active()), body.reason());
    }

    @PutMapping("/org-units/{code}/active")
    @PreAuthorize(NATIONAL_ADMIN)
    void unitActive(@PathVariable String code, @RequestBody ActiveRequest body) {
        org.setUnitActive(code, active(body.active()), body.reason());
    }

    @GetMapping("/setup/coverage")
    @PreAuthorize("hasRole('R21')")
    Map<String, List<String>> coverage() {
        return Map.of("districtsWithoutOffice", org.uncoveredDistricts());
    }

    private static boolean active(Boolean active) {
        if (active == null) throw new ApiException("BAD_VALUE", 422, "Say whether it is active");
        return active;
    }

    private static Scope scope(String level, String code) {
        try {
            return new Scope(ScopeLevel.valueOf(level),
                    "NATIONAL".equals(level) ? "ALL" : java.util.Objects.requireNonNull(code));
        } catch (RuntimeException e) {
            throw new ApiException("SCOPE_NOT_ALLOWED", 422, "Unknown or missing area");
        }
    }
}
