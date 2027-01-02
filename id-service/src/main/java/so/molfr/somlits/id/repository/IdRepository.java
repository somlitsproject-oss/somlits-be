package so.molfr.somlits.id.repository;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.id.model.IdKind;
import so.molfr.somlits.id.model.IssuedId;

/** All database access of the ID service. */
@Repository
public class IdRepository {
    private static final String FIND_BY_KEY =
            "SELECT id_value, id_type, request_scope FROM identity.id_issued WHERE request_key = ?";

    // One statement: PostgreSQL locks the counter row, so two callers never read the same value.
    private static final String NEXT_NUMBER =
            "INSERT INTO identity.id_sequence (id_type, scope, last_value) VALUES (?, ?, 1) "
            + "ON CONFLICT (id_type, scope) DO UPDATE SET last_value = id_sequence.last_value + 1 "
            + "RETURNING last_value";

    private static final String SAVE =
            "INSERT INTO identity.id_issued (id_value, id_type, scope, request_scope, seq, request_key, issued_by) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (request_key) DO NOTHING";

    private final JdbcTemplate jdbc;

    public IdRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns null when this request key was never used. */
    public IssuedId findByKey(String requestKey) {
        List<Map<String, Object>> rows = jdbc.queryForList(FIND_BY_KEY, requestKey);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        String value = (String) row.get("id_value");
        IdKind kind = IdKind.valueOf((String) row.get("id_type"));
        String requestScope = (String) row.get("request_scope");
        return new IssuedId(value, kind, requestScope);
    }

    /** Adds one to the counter and returns the new number. */
    public long nextNumber(IdKind kind, String counterScope) {
        return jdbc.queryForObject(NEXT_NUMBER, Long.class, kind.name(), counterScope);
    }

    /** Returns false when the request key is already taken. */
    public boolean save(IssuedId issued, String counterScope, long sequence, String requestKey, String issuedBy) {
        int rowsInserted = jdbc.update(SAVE, issued.getValue(), issued.getKind().name(), counterScope,
                issued.getRequestScope(), sequence, requestKey, issuedBy);
        return rowsInserted == 1;
    }
}
