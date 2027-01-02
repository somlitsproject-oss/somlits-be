package so.molfr.somlits.settings.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.model.Definition;
import so.molfr.somlits.settings.model.OpenValue;
import so.molfr.somlits.settings.model.SettingHistory;
import so.molfr.somlits.settings.model.SettingValue;

/** The setting_definition and setting_value tables. A value with no valid_to is the current one. */
@Repository
public class SettingRepository {
    private final JdbcTemplate jdbc;

    public SettingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns null when there is no such setting. */
    public Definition findDefinition(String key) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("SELECT * FROM platform.setting_definition WHERE key = ?", key);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new Definition((String) row.get("key"), Definition.Type.valueOf((String) row.get("type")),
                (String) row.get("default_value"), (String) row.get("min_value"), (String) row.get("max_value"),
                ScopeLevel.valueOf((String) row.get("lowest_level")), (String) row.get("description"));
    }

    public List<String> findAllKeys() {
        return jdbc.queryForList("SELECT key FROM platform.setting_definition ORDER BY key", String.class);
    }

    public List<SettingValue> findCurrentValues(String key) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT scope_level, scope_code, value, version FROM platform.setting_value "
                + "WHERE key = ? AND valid_to IS NULL ORDER BY scope_level, scope_code", key);
        List<SettingValue> values = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            values.add(new SettingValue((String) row.get("scope_level"), (String) row.get("scope_code"),
                    (String) row.get("value"), ((Number) row.get("version")).intValue()));
        }
        return values;
    }

    /** Every value the setting has ever had, newest first. */
    public List<SettingHistory> findHistory(String key) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT scope_level, scope_code, value, version, reason, changed_by, valid_from, valid_to "
                + "FROM platform.setting_value WHERE key = ? ORDER BY valid_from DESC, version DESC", key);
        List<SettingHistory> history = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            history.add(new SettingHistory((String) row.get("scope_level"), (String) row.get("scope_code"),
                    (String) row.get("value"), ((Number) row.get("version")).intValue(), (String) row.get("reason"),
                    (UUID) row.get("changed_by"), toInstant(row.get("valid_from")), toInstant(row.get("valid_to"))));
        }
        return history;
    }

    /** The current value for exactly this area, or null. */
    public OpenValue findCurrentValue(String key, Scope scope) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT value_id, value, version FROM platform.setting_value "
                + "WHERE key = ? AND scope_level = ? AND scope_code = ? AND valid_to IS NULL",
                key, scope.level().name(), scope.code());
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new OpenValue((UUID) row.get("value_id"), (String) row.get("value"),
                ((Number) row.get("version")).intValue());
    }

    /** Counts on past removed values, so an old screen's version never matches a newer value. */
    public int findNextVersion(String key, Scope scope) {
        return jdbc.queryForObject("SELECT coalesce(max(version), 0) + 1 FROM platform.setting_value "
                + "WHERE key = ? AND scope_level = ? AND scope_code = ?",
                Integer.class, key, scope.level().name(), scope.code());
    }

    /** Returns false when someone else closed the row first. */
    public boolean close(UUID valueId, Instant now) {
        int rowsChanged = jdbc.update(
                "UPDATE platform.setting_value SET valid_to = ? WHERE value_id = ? AND valid_to IS NULL",
                Timestamp.from(now), valueId);
        return rowsChanged > 0;
    }

    /** Returns false when the current value of the area no longer has this version. */
    public boolean closeVersion(String key, Scope scope, int version, Instant now) {
        int rowsChanged = jdbc.update("UPDATE platform.setting_value SET valid_to = ? "
                + "WHERE key = ? AND scope_level = ? AND scope_code = ? AND version = ? AND valid_to IS NULL",
                Timestamp.from(now), key, scope.level().name(), scope.code(), version);
        return rowsChanged > 0;
    }

    public void insert(String key, Scope scope, String value, int version, String reason, UUID changedBy,
                       Instant now) {
        jdbc.update("INSERT INTO platform.setting_value "
                + "(value_id, key, scope_level, scope_code, value, version, reason, changed_by, valid_from) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), key, scope.level().name(), scope.code(), value, version, reason, changedBy,
                Timestamp.from(now));
    }

    private static Instant toInstant(Object timestamp) {
        if (timestamp == null) {
            return null;
        }
        return ((Timestamp) timestamp).toInstant();
    }
}
