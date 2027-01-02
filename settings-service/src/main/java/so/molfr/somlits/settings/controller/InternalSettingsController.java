package so.molfr.somlits.settings.controller;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.settings.exception.SettingsException;
import so.molfr.somlits.settings.service.OrgService;
import so.molfr.somlits.settings.service.SettingsService;

/** What the other services read. /internal needs the internal key. */
@RestController
public class InternalSettingsController {
    private final SettingsService settingsService;
    private final OrgService orgService;

    public InternalSettingsController(SettingsService settingsService, OrgService orgService) {
        this.settingsService = settingsService;
        this.orgService = orgService;
    }

    @GetMapping("/internal/settings/{key}")
    public Map<String, String> value(@PathVariable String key,
                                     @RequestParam(required = false) String district) {
        if (district != null && !district.matches("\\d{4}")) {
            throw new SettingsException("BAD_VALUE", 422, "A district code has four digits");
        }
        return Map.of("value", settingsService.raw(key, district));
    }

    @GetMapping("/internal/regions/{region}/state")
    public Map<String, String> state(@PathVariable String region) {
        // A HashMap because the value may be null, which Map.of does not allow.
        Map<String, String> body = new HashMap<>();
        body.put("state", orgService.stateOfRegion(region).orElse(null));
        return body;
    }

    @GetMapping("/internal/districts/{district}/office")
    public Map<String, String> office(@PathVariable String district) {
        String office = null;
        Optional<UUID> officeId = orgService.officeFor(district);
        if (officeId.isPresent()) {
            office = officeId.get().toString();
        }
        Map<String, String> body = new HashMap<>();
        body.put("office", office);
        return body;
    }
}
