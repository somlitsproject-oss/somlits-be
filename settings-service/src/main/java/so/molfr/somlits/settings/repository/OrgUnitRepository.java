package so.molfr.somlits.settings.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.settings.model.OrgUnit;

/** The org_unit table: states, regions and districts. */
@Repository
public class OrgUnitRepository {
    private final JdbcTemplate jdbc;

    public OrgUnitRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns the state code of a region, or null. */
    public String findStateOfRegion(String regionCode) {
        return first("SELECT parent_code FROM platform.org_unit WHERE code = ? AND level = 'REGION'", regionCode);
    }

    /** Returns null when the code is not used yet. */
    public String findName(String code) {
        return first("SELECT name FROM platform.org_unit WHERE code = ?", code);
    }

    /** True when an open (active) unit of that level exists. */
    public boolean isOpen(String code, String level) {
        return count("SELECT count(*) FROM platform.org_unit WHERE code = ? AND level = ? AND active",
                code, level) == 1;
    }

    public boolean isOpen(String code) {
        return count("SELECT count(*) FROM platform.org_unit WHERE code = ? AND active", code) > 0;
    }

    public boolean hasOpenChildren(String code) {
        return count("SELECT count(*) FROM platform.org_unit WHERE parent_code = ? AND active", code) > 0;
    }

    /**
     * Adds the unit, or only renames it when the code already has the same level and parent.
     * Returns false when the code belongs to a different unit.
     */
    public boolean insertOrRename(String code, String level, String name, String parentCode) {
        int rowsChanged = jdbc.update(
                "INSERT INTO platform.org_unit AS o (code, level, name, parent_code, active) "
                + "VALUES (?, ?, ?, ?, true) "
                + "ON CONFLICT (code) DO UPDATE SET name = excluded.name "
                + "WHERE o.level = excluded.level AND o.parent_code IS NOT DISTINCT FROM excluded.parent_code",
                code, level, name, parentCode);
        return rowsChanged > 0;
    }

    public List<OrgUnit> findAll() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT code, level, name, parent_code, active FROM platform.org_unit ORDER BY code");
        List<OrgUnit> units = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            units.add(new OrgUnit((String) row.get("code"), (String) row.get("level"), (String) row.get("name"),
                    (String) row.get("parent_code"), (Boolean) row.get("active")));
        }
        return units;
    }

    public void setActive(String code, boolean active) {
        jdbc.update("UPDATE platform.org_unit SET active = ? WHERE code = ?", active, code);
    }

    private String first(String sql, Object param) {
        List<String> values = jdbc.queryForList(sql, String.class, param);
        if (values.isEmpty()) {
            return null;
        }
        return values.get(0);
    }

    private long count(String sql, Object... params) {
        return jdbc.queryForObject(sql, Long.class, params);
    }
}
