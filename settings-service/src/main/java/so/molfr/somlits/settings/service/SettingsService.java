package so.molfr.somlits.settings.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.RegionStates;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;
import so.molfr.somlits.settings.exception.SettingsException;
import so.molfr.somlits.settings.model.Definition;
import so.molfr.somlits.settings.model.OpenValue;
import so.molfr.somlits.settings.model.Setting;
import so.molfr.somlits.settings.model.SettingChanged;
import so.molfr.somlits.settings.model.SettingHistory;
import so.molfr.somlits.settings.model.SettingValue;
import so.molfr.somlits.settings.repository.SettingRepository;
import so.molfr.somlits.settings.util.Lookup;

/** Reading and changing settings. Values are cached for 60 seconds. */
@Service
public class SettingsService implements SettingsClient {
    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);
    private static final Duration CACHE_TIME = Duration.ofSeconds(60);

    /** One setting with its current values ("LEVEL:code" to value), and when it was read. */
    private static class CachedSetting {
        private final Definition definition;
        private final Map<String, String> values;
        private final Instant loaded;

        CachedSetting(Definition definition, Map<String, String> values, Instant loaded) {
            this.definition = definition;
            this.values = values;
            this.loaded = loaded;
        }
    }

    /** Looks each region up only once while one history list is filtered. */
    private static class RememberedRegionStates implements RegionStates {
        private final OrgService org;
        private final Map<String, Optional<String>> states = new HashMap<>();

        RememberedRegionStates(OrgService org) {
            this.org = org;
        }

        @Override
        public Optional<String> stateOfRegion(String regionCode) {
            if (!states.containsKey(regionCode)) {
                states.put(regionCode, org.stateOfRegion(regionCode));
            }
            return states.get(regionCode);
        }
    }

    private final SettingRepository repository;
    private final Clock clock;
    private final OrgService org;
    private final AuditClient audit;
    private final ApplicationEventPublisher events;
    private final Map<String, CachedSetting> cache = new ConcurrentHashMap<>();

    public SettingsService(SettingRepository repository, Clock clock, OrgService org, AuditClient audit,
                           ApplicationEventPublisher events) {
        this.repository = repository;
        this.clock = clock;
        this.org = org;
        this.audit = audit;
        this.events = events;
    }

    // ---------- reading ----------

    @Override
    public <T> T get(Key<T> key) {
        return get(key, null);
    }

    @Override
    public <T> T get(Key<T> key, String districtCode) {
        CachedSetting setting = cached(key.name());
        String raw = effectiveValue(setting, districtCode);
        try {
            return key.type().cast(setting.definition.parse(raw));
        } catch (ApiException e) {
            // Fail safe: a broken stored value must not switch a rule off.
            log.error("Unreadable value for {}, using the default", key.name(), e);
            return key.type().cast(setting.definition.parse(setting.definition.getDefaultValue()));
        }
    }

    /** The effective value as text, for other services. */
    public String raw(String key, String districtCode) {
        return effectiveValue(cached(key), districtCode);
    }

    private String effectiveValue(CachedSetting setting, String districtCode) {
        String state = null;
        if (districtCode != null) {
            state = org.stateOfRegion(districtCode.substring(0, 2)).orElse(null);
        }
        String value = Lookup.find(setting.values, districtCode, state);
        if (value == null) {
            return setting.definition.getDefaultValue();
        }
        return value;
    }

    private CachedSetting cached(String key) {
        Instant now = clock.instant();
        CachedSetting setting = cache.get(key);
        if (setting != null && !now.isBefore(setting.loaded) && now.isBefore(setting.loaded.plus(CACHE_TIME))) {
            return setting;
        }
        Map<String, String> values = new HashMap<>();
        for (SettingValue current : repository.findCurrentValues(key)) {
            values.put(current.getScopeLevel() + ":" + current.getScopeCode(), current.getValue());
        }
        setting = new CachedSetting(definition(key), values, now);
        cache.put(key, setting);
        return setting;
    }

    public Definition definition(String key) {
        Definition definition = repository.findDefinition(key);
        if (definition == null) {
            throw new SettingsException("UNKNOWN_KEY", 404, "No such setting: " + key);
        }
        return definition;
    }

    public List<Setting> all() {
        List<Setting> settings = new ArrayList<>();
        for (String key : repository.findAllKeys()) {
            settings.add(new Setting(definition(key), repository.findCurrentValues(key)));
        }
        return settings;
    }

    /**
     * The history the signed-in administrator may see: what applies to their area, that is its own
     * values and those above and below it (FR-UR-93).
     */
    public List<SettingHistory> visibleHistory(String key) {
        definition(key);   // refuses an unknown key
        List<Grant> adminGrants = new ArrayList<>();
        for (Grant grant : Caller.access().grants()) {
            if (grant.roleCode().equals("R21") || grant.roleCode().equals("R22")) {
                adminGrants.add(grant);
            }
        }
        RegionStates regionStates = new RememberedRegionStates(org);
        List<SettingHistory> visible = new ArrayList<>();
        for (SettingHistory entry : repository.findHistory(key)) {
            Scope area = new Scope(ScopeLevel.valueOf(entry.getScopeLevel()), entry.getScopeCode());
            if (concerns(area, adminGrants, regionStates)) {
                visible.add(entry);
            }
        }
        return visible;
    }

    private boolean concerns(Scope area, List<Grant> grants, RegionStates regionStates) {
        for (Grant grant : grants) {
            if (grant.scope().covers(area, regionStates) || area.covers(grant.scope(), regionStates)) {
                return true;
            }
        }
        return false;
    }

    // ---------- changing ----------

    /** expectedVersion is the version the caller read; 0 when the area had no value. */
    @Transactional
    public SettingValue change(String key, Scope scope, String value, String reason, int expectedVersion, UUID by) {
        Definition definition = definition(key);
        requireReason(reason);
        definition.check(value);
        if (!definition.allows(scope.level()) || !org.exists(scope)) {
            throw new SettingsException("SCOPE_NOT_ALLOWED", 422, "This setting cannot be set for that area");
        }
        OpenValue open = repository.findCurrentValue(key, scope);
        int currentVersion = open == null ? 0 : open.getVersion();
        if (currentVersion != expectedVersion) {
            throw conflict();
        }

        Instant now = clock.instant();
        int nextVersion = repository.findNextVersion(key, scope);
        if (open != null && !repository.close(open.getId(), now)) {
            throw conflict();
        }
        try {
            repository.insert(key, scope, value, nextVersion, reason, by, now);
        } catch (DuplicateKeyException e) {
            throw conflict();
        }
        String before = open == null ? null : open.getValue();
        recordChange("SETTING_CHANGED", key, scope, before, value, reason);
        events.publishEvent(new SettingChanged(key, scope));
        return new SettingValue(scope.level().name(), scope.code(), value, nextVersion);
    }

    @Transactional
    public void remove(String key, Scope scope, String reason, int expectedVersion) {
        definition(key);
        requireReason(reason);
        OpenValue open = repository.findCurrentValue(key, scope);
        if (open == null) {
            throw new SettingsException("NOT_SET", 404, "No value is set for that area");
        }
        if (open.getVersion() != expectedVersion
                || !repository.closeVersion(key, scope, expectedVersion, clock.instant())) {
            throw conflict();
        }
        recordChange("SETTING_REMOVED", key, scope, open.getValue(), null, reason);
        events.publishEvent(new SettingChanged(key, scope));
    }

    private void recordChange(String action, String key, Scope scope, String before, String after, String reason) {
        String district = null;
        if (scope.level() == ScopeLevel.DISTRICT) {
            district = scope.code();
        }
        audit.record(AuditEvent.of(action)
                .record("SETTING", key + "@" + scope.level() + ":" + scope.code())
                .change(before, after)
                .reason(reason)
                .district(district)
                .build());
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new SettingsException("REASON_REQUIRED", 422, "Give a reason");
        }
    }

    private static SettingsException conflict() {
        return new SettingsException("VERSION_CONFLICT", 409, "Someone else changed it first; read it again");
    }

    /** Runs after the change has been saved. */
    @TransactionalEventListener
    public void forget(SettingChanged event) {
        cache.remove(event.getKey());
    }
}
