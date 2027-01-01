package so.molfr.somlits.settings.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.settings.api.CodeListClient;

@Service
public class CodeListService implements CodeListClient {
    private static final String SELECT =
            "SELECT code, label_so, label_en, label_ar, active, revision FROM platform.code_item WHERE list_name = ?";

    private record Labels(String labelSo, String labelEn, String labelAr, boolean active) {}

    private final JdbcClient db;
    private final AuditClient audit;
    private final ObjectMapper json;

    CodeListService(JdbcClient db, AuditClient audit, ObjectMapper json) {
        this.db = db;
        this.audit = audit;
        this.json = json;
    }

    @Override
    public List<CodeItem> activeItems(String listName) {
        return query(SELECT + " AND active ORDER BY code", listName);
    }

    /** Every item changed after the revision, including deactivated ones, so a tablet can catch up. */
    public List<CodeItem> changesSince(String listName, long revision) {
        return query(SELECT + " AND revision > ? ORDER BY revision", listName, revision);
    }

    @Override
    public boolean isActive(String listName, String code) {
        for (CodeItem item : activeItems(listName)) {
            if (item.code().equals(code)) return true;
        }
        return false;
    }

    private List<CodeItem> query(String sql, Object... params) {
        return db.sql(sql).params(params)
                .query((rs, i) -> new CodeItem(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getBoolean(5), rs.getLong(6))).list();
    }

    @Transactional
    public void save(String listName, String code, String so, String en, String ar, boolean active, String reason) {
        if (so == null || so.isBlank() || en == null || en.isBlank()) {
            throw new ApiException("BAD_VALUE", 422, "A Somali and an English label are required");
        }
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        // Writers queue here so revisions become visible in order and no tablet skips one.
        db.sql("SELECT pg_advisory_xact_lock(hashtext('platform.code_item'))").query((rs, i) -> 0).single();
        // A new list comes with a migration, like a new setting: a mistyped name must not create one.
        if (db.sql("SELECT count(*) FROM platform.code_item WHERE list_name = ?").param(listName)
                .query(Long.class).single() == 0) {
            throw new ApiException("UNKNOWN_LIST", 404, "No such list: " + listName);
        }
        String before = null;
        List<CodeItem> existing = query(SELECT + " AND code = ?", listName, code);
        if (!existing.isEmpty()) {
            CodeItem item = existing.get(0);
            Labels labels = new Labels(item.labelSo(), item.labelEn(), item.labelAr(), item.active());
            before = json.valueToTree(labels).toString();
        }
        db.sql("""
                INSERT INTO platform.code_item (list_name, code, label_so, label_en, label_ar, active, revision)
                VALUES (?, ?, ?, ?, ?, ?, nextval('platform.code_revision'))
                ON CONFLICT (list_name, code) DO UPDATE SET label_so = excluded.label_so,
                  label_en = excluded.label_en, label_ar = excluded.label_ar, active = excluded.active,
                  revision = excluded.revision""")
                .params(Arrays.asList(listName, code, so, en, ar, active)).update();
        audit.record(AuditEvent.of("CODE_ITEM_SAVED").record("CODE_ITEM", listName + ":" + code)
                .change(before, json.valueToTree(new Labels(so, en, ar, active)).toString()).reason(reason).build());
    }
}
