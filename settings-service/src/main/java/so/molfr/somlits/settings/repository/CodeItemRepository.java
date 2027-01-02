package so.molfr.somlits.settings.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.settings.model.CodeItem;

/** The code_item table. */
@Repository
public class CodeItemRepository {
    private static final String SELECT =
            "SELECT code, label_so, label_en, label_ar, active, revision FROM platform.code_item WHERE list_name = ?";

    private final JdbcTemplate jdbc;

    public CodeItemRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<CodeItem> findActive(String listName) {
        return query(SELECT + " AND active ORDER BY code", listName);
    }

    public List<CodeItem> findChangedSince(String listName, long revision) {
        return query(SELECT + " AND revision > ? ORDER BY revision", listName, revision);
    }

    /** Returns null when the list has no such code. */
    public CodeItem find(String listName, String code) {
        List<CodeItem> items = query(SELECT + " AND code = ?", listName, code);
        if (items.isEmpty()) {
            return null;
        }
        return items.get(0);
    }

    public boolean listExists(String listName) {
        long items = jdbc.queryForObject("SELECT count(*) FROM platform.code_item WHERE list_name = ?",
                Long.class, listName);
        return items > 0;
    }

    /** Writers queue here so revisions become visible in order and no tablet skips one. */
    public void lockForWriting() {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext('platform.code_item'))");
    }

    /** Adds the item, or changes it when the code already exists. Either way it gets a new revision. */
    public void save(String listName, String code, String so, String en, String ar, boolean active) {
        jdbc.update("INSERT INTO platform.code_item (list_name, code, label_so, label_en, label_ar, active, revision) "
                + "VALUES (?, ?, ?, ?, ?, ?, nextval('platform.code_revision')) "
                + "ON CONFLICT (list_name, code) DO UPDATE SET label_so = excluded.label_so, "
                + "label_en = excluded.label_en, label_ar = excluded.label_ar, active = excluded.active, "
                + "revision = excluded.revision",
                listName, code, so, en, ar, active);
    }

    private List<CodeItem> query(String sql, Object... params) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, params);
        List<CodeItem> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            items.add(new CodeItem((String) row.get("code"), (String) row.get("label_so"),
                    (String) row.get("label_en"), (String) row.get("label_ar"), (Boolean) row.get("active"),
                    ((Number) row.get("revision")).longValue()));
        }
        return items;
    }
}
