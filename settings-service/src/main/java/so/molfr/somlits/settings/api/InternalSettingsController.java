package so.molfr.somlits.settings.api;

import java.util.Optional;
import java.util.UUID;
import so.molfr.somlits.common.ApiException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.settings.app.OrgService;
import so.molfr.somlits.settings.app.SettingsService;

@RestController
class InternalSettingsController {
    private final SettingsService settings;
    private final OrgService org;

    InternalSettingsController(SettingsService settings, OrgService org) {
        this.settings = settings;
        this.org = org;
    }

    @GetMapping("/internal/settings/{key}")
    Map<String, String> value(@PathVariable String key, @RequestParam(required = false) String district) {
        if (district != null && !district.matches("\\d{4}")) {
            throw new ApiException("BAD_VALUE", 422, "A district code has four digits");
        }
        return Map.of("value", settings.raw(key, district));
    }

    @GetMapping("/internal/regions/{region}/state")
    Map<String, String> state(@PathVariable String region) {
        Map<String, String> body = new HashMap<>();
        body.put("state", org.stateOfRegion(region).orElse(null));
        return body;
    }

    @GetMapping("/internal/districts/{district}/office")
    Map<String, String> office(@PathVariable String district) {
        Map<String, String> body = new HashMap<>();
        String office = null;
        Optional<UUID> officeId = org.officeFor(district);
        if (officeId.isPresent()) office = officeId.get().toString();
        body.put("office", office);
        return body;
    }
}
