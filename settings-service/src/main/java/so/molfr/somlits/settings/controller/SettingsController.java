package so.molfr.somlits.settings.controller;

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
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.exception.SettingsException;
import so.molfr.somlits.settings.model.ActiveRequest;
import so.molfr.somlits.settings.model.AssignRequest;
import so.molfr.somlits.settings.model.ChangeRequest;
import so.molfr.somlits.settings.model.CodeItem;
import so.molfr.somlits.settings.model.ItemRequest;
import so.molfr.somlits.settings.model.OfficeRequest;
import so.molfr.somlits.settings.model.OrgUnit;
import so.molfr.somlits.settings.model.RemoveRequest;
import so.molfr.somlits.settings.model.Setting;
import so.molfr.somlits.settings.model.SettingHistory;
import so.molfr.somlits.settings.model.SettingValue;
import so.molfr.somlits.settings.service.CodeListService;
import so.molfr.somlits.settings.service.OrgService;
import so.molfr.somlits.settings.service.SettingsService;

/** Settings, code lists, government structure and offices. @PreAuthorize says who may call each one. */
@RestController
@RequestMapping("/v1")
public class SettingsController {
    private static final String NATIONAL_ADMIN = "@adminCheck.national()";

    private final SettingsService settingsService;
    private final OrgService orgService;
    private final CodeListService codeListService;

    public SettingsController(SettingsService settingsService, OrgService orgService,
                              CodeListService codeListService) {
        this.settingsService = settingsService;
        this.orgService = orgService;
        this.codeListService = codeListService;
    }

    // ---------- settings ----------

    @GetMapping("/settings")
    @PreAuthorize("hasRole('R21')")
    public List<Setting> all() {
        return settingsService.all();
    }

    /** If-Match is the version you read; 0 when the area has no value yet. */
    @PutMapping("/settings/{key}")
    @PreAuthorize(NATIONAL_ADMIN) // MoLFR decides, even for one district's switch (FR-UR-06, FR-UR-76)
    public SettingValue change(@PathVariable String key, @RequestHeader("If-Match") int version,
                               @RequestBody ChangeRequest request) {
        Scope scope = toScope(request.getScopeLevel(), request.getScopeCode());
        return settingsService.change(key, scope, request.getValue(), request.getReason(), version,
                Caller.access().accountId());
    }

    /** Takes a value away, so the wider area's value (or the default) applies again. */
    @PostMapping("/settings/{key}/remove")
    @PreAuthorize(NATIONAL_ADMIN)
    public void remove(@PathVariable String key, @RequestHeader("If-Match") int version,
                       @RequestBody RemoveRequest request) {
        Scope scope = toScope(request.getScopeLevel(), request.getScopeCode());
        settingsService.remove(key, scope, request.getReason(), version);
    }

    @GetMapping("/settings/{key}/history")
    @PreAuthorize("hasAnyRole('R21','R22')")
    public List<SettingHistory> history(@PathVariable String key) {
        return settingsService.visibleHistory(key);
    }

    // ---------- code lists ----------

    @GetMapping("/code-lists/{name}")
    public List<CodeItem> items(@PathVariable String name, @RequestParam(required = false) Long since) {
        if (since == null) {
            return codeListService.activeItems(name);
        }
        return codeListService.changesSince(name, since);
    }

    @PutMapping("/code-lists/{name}/items/{code}")
    @PreAuthorize(NATIONAL_ADMIN)
    public void saveItem(@PathVariable String name, @PathVariable String code,
                         @RequestBody ItemRequest request) {
        // An item is active unless the request says otherwise.
        boolean active = request.getActive() == null || request.getActive();
        codeListService.save(name, code, request.getLabelSo(), request.getLabelEn(), request.getLabelAr(),
                active, request.getReason());
    }

    // ---------- government structure and offices ----------

    @GetMapping("/org-units")
    public Map<String, Object> orgUnits() {
        return Map.of("units", orgService.units(), "offices", orgService.offices());
    }

    @PostMapping("/org-units")
    @PreAuthorize(NATIONAL_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public void addUnits(@RequestBody List<OrgUnit> units) {
        orgService.addUnits(units);
    }

    @PostMapping("/offices")
    @PreAuthorize(NATIONAL_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> addOffice(@RequestBody OfficeRequest request) {
        UUID officeId = orgService.addOffice(request.getName(), request.getLevel(), request.getOrgUnitCode(),
                request.getContact());
        return Map.of("officeId", officeId);
    }

    @PutMapping("/org-units/{district}/office")
    @PreAuthorize(NATIONAL_ADMIN)
    public void assign(@PathVariable String district, @RequestBody AssignRequest request) {
        orgService.assignOffice(district, request.getOfficeId(), request.getReason());
    }

    @PutMapping("/offices/{officeId}/active")
    @PreAuthorize(NATIONAL_ADMIN)
    public void officeActive(@PathVariable UUID officeId, @RequestBody ActiveRequest request) {
        orgService.setOfficeActive(officeId, required(request.getActive()), request.getReason());
    }

    @PutMapping("/org-units/{code}/active")
    @PreAuthorize(NATIONAL_ADMIN)
    public void unitActive(@PathVariable String code, @RequestBody ActiveRequest request) {
        orgService.setUnitActive(code, required(request.getActive()), request.getReason());
    }

    @GetMapping("/setup/coverage")
    @PreAuthorize("hasRole('R21')")
    public Map<String, List<String>> coverage() {
        return Map.of("districtsWithoutOffice", orgService.uncoveredDistricts());
    }

    // ---------- input ----------

    private static boolean required(Boolean active) {
        if (active == null) {
            throw new SettingsException("BAD_VALUE", 422, "Say whether it is active");
        }
        return active;
    }

    private static Scope toScope(String level, String code) {
        if ("NATIONAL".equals(level)) {
            return new Scope(ScopeLevel.NATIONAL, "ALL");
        }
        if (level == null || code == null) {
            throw badArea();
        }
        try {
            return new Scope(ScopeLevel.valueOf(level), code);
        } catch (IllegalArgumentException e) {
            throw badArea();
        }
    }

    private static SettingsException badArea() {
        return new SettingsException("SCOPE_NOT_ALLOWED", 422, "Unknown or missing area");
    }
}
