package so.molfr.somlits.settings.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;
import so.molfr.somlits.settings.domain.Definition;
import so.molfr.somlits.settings.domain.Lookup;

@Service
public class SettingsService implements SettingsClient {
    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);
    private static final Duration CACHE = Duration.ofSeconds(60);

    public record SettingChanged(String key, Scope scope) {}
    public record Value(String scopeLevel, String scopeCode, String value, int version) {}
    public record Setting(Definition definition, List<Value> values) {}
    public record History(String scopeLevel, String scopeCode, String value, int version, String reason,
                          UUID changedBy, Instant validFrom, Instant validTo) {}

    private record Cached(Definition definition, Map<String, String> values, Instant loaded) {}

    private final JdbcClient db;
    private final Clock clock;
    private final OrgService org;
    private final AuditClient audit;
    private final ApplicationEventPublisher events;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    SettingsService(JdbcClient db, Clock clock, OrgService org, AuditClient audit, ApplicationEventPublisher events) {
        this.db = db;
        this.clock = clock;
        this.org = org;
        this.audit = audit;
        this.events = events;
    }

    @Override
    public <T> T get(Key<T> key) {
        return get(key, null);
    }

    @Override
    public <T> T get(Key<T> key, String districtCode) {
        Cached c = cached(key.name());
        String state = districtCode == null ? null
                : org.stateOfRegion(districtCode.substring(0, 2)).orElse(null);
        String raw = Lookup.find(c.values(), districtCode, state).orElse(c.definition().defaultValue());
        try {
            return key.type().cast(c.definition().parse(raw));
        } catch (ApiException e) {
            // Fail safe: a broken stored value must not switch a rule off.
            log.error("Unreadable value for {}, using the default", key.name(), e);
            return key.type().cast(c.definition().parse(c.definition().defaultValue()));
        }
    }

    /** The effective value as text, for other services. */
    public String raw(String key, String districtCode) {
        Cached c = cached(key);
        String state = districtCode == null ? null
                : org.stateOfRegion(districtCode.substring(0, 2)).orElse(null);
        return Lookup.find(c.values(), districtCode, state).orElse(c.definition().defaultValue());
    }

    private Cached cached(String key) {
        Instant now = clock.instant();
        Cached c = cache.get(key);
        if (c != null && !now.isBefore(c.loaded()) && now.isBefore(c.loaded().plus(CACHE))) return c;
        Map<String, String> values = new HashMap<>();
        for (Value open : openValues(key)) values.put(open.scopeLevel() + ":" + open.scopeCode(), open.value());
        c = new Cached(definition(key), values, now);
        cache.put(key, c);
        return c;
    }

    public Definition definition(String key) {
        return db.sql("SELECT * FROM platform.setting_definition WHERE key = ?").param(key)
                .query((rs, i) -> new Definition(rs.getString("key"),
                        Definition.Type.valueOf(rs.getString("type")), rs.getString("default_value"),
                        rs.getString("min_value"), rs.getString("max_value"),
                        ScopeLevel.valueOf(rs.getString("lowest_level")), rs.getString("description")))
                .optional()
                .orElseThrow(() -> new ApiException("UNKNOWN_KEY", 404, "No such setting: " + key));
    }

    private List<Value> openValues(String key) {
        return db.sql("""
                SELECT scope_level, scope_code, value, version FROM platform.setting_value
                WHERE key = ? AND valid_to IS NULL ORDER BY scope_level, scope_code""")
                .param(key)
                .query((rs, i) -> new Value(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)))
                .list();
    }

    public List<Setting> all() {
        List<String> keys = db.sql("SELECT key FROM platform.setting_definition ORDER BY key")
                .query(String.class).list();
        List<Setting> settings = new ArrayList<>();
        for (String key : keys) settings.add(new Setting(definition(key), openValues(key)));
        return settings;
    }

    public List<History> history(String key) {
        definition(key);
        return db.sql("""
                SELECT scope_level, scope_code, value, version, reason, changed_by, valid_from, valid_to
                FROM platform.setting_value WHERE key = ? ORDER BY valid_from DESC, version DESC""")
                .param(key)
                .query((rs, i) -> new History(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getString(5), rs.getObject(6, UUID.class), rs.getTimestamp(7).toInstant(),
                        rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant()))
                .list();
    }

    @Transactional
    public Value change(String key, Scope scope, String value, String reason, int expectedVersion, UUID by) {
        Definition def = definition(key);
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        def.check(value);
        if (!def.allows(scope.level()) || !org.exists(scope)) {
            throw new ApiException("SCOPE_NOT_ALLOWED", 422, "This setting cannot be set for that area");
        }
        record Open(UUID id, String value, int version) {}
        Open open = db.sql("""
                SELECT value_id, value, version FROM platform.setting_value
                WHERE key = ? AND scope_level = ? AND scope_code = ? AND valid_to IS NULL""")
                .params(key, scope.level().name(), scope.code())
                .query((rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3)))
                .optional().orElse(null);
        int current = open == null ? 0 : open.version();
        if (current != expectedVersion) throw conflict();

        Timestamp now = Timestamp.from(clock.instant());
        // Counts on past removed values, so an old screen's version never matches a newer value.
        int next = db.sql("""
                SELECT coalesce(max(version), 0) + 1 FROM platform.setting_value
                WHERE key = ? AND scope_level = ? AND scope_code = ?""")
                .params(key, scope.level().name(), scope.code()).query(Integer.class).single();
        if (open != null && db.sql("UPDATE platform.setting_value SET valid_to = ? WHERE value_id = ? AND valid_to IS NULL")
                .params(now, open.id()).update() == 0) {
            throw conflict();
        }
        try {
            db.sql("""
                    INSERT INTO platform.setting_value
                    (value_id, key, scope_level, scope_code, value, version, reason, changed_by, valid_from)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(UUID.randomUUID(), key, scope.level().name(), scope.code(), value, next,
                            reason, by, now)
                    .update();
        } catch (DuplicateKeyException e) {
            throw conflict();
        }
        audit.record(AuditEvent.of("SETTING_CHANGED")
                .record("SETTING", key + "@" + scope.level() + ":" + scope.code())
                .change(open == null ? null : open.value(), value)
                .reason(reason)
                .district(scope.level() == ScopeLevel.DISTRICT ? scope.code() : null)
                .build());
        events.publishEvent(new SettingChanged(key, scope));
        return new Value(scope.level().name(), scope.code(), value, next);
    }

    @Transactional
    public void remove(String key, Scope scope, String reason, int expectedVersion) {
        definition(key);
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        Value open = null;
        for (Value value : openValues(key)) {
            if (value.scopeLevel().equals(scope.level().name()) && value.scopeCode().equals(scope.code())) {
                open = value;
                break;
            }
        }
        if (open == null) throw new ApiException("NOT_SET", 404, "No value is set for that area");
        if (open.version() != expectedVersion || db.sql("""
                UPDATE platform.setting_value SET valid_to = ?
                WHERE key = ? AND scope_level = ? AND scope_code = ? AND version = ? AND valid_to IS NULL""")
                .params(Timestamp.from(clock.instant()), key, scope.level().name(), scope.code(), expectedVersion)
                .update() == 0) {
            throw conflict();
        }
        audit.record(AuditEvent.of("SETTING_REMOVED")
                .record("SETTING", key + "@" + scope.level() + ":" + scope.code())
                .change(open.value(), null)
                .reason(reason)
                .district(scope.level() == ScopeLevel.DISTRICT ? scope.code() : null)
                .build());
        events.publishEvent(new SettingChanged(key, scope));
    }

    private static ApiException conflict() {
        return new ApiException("VERSION_CONFLICT", 409, "Someone else changed it first; read it again");
    }

    @TransactionalEventListener
    void forget(SettingChanged event) {
        cache.remove(event.key());
    }
}
