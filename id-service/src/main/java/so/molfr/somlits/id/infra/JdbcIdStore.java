package so.molfr.somlits.id.infra;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdStore;

@Repository
class JdbcIdStore implements IdStore {
    private final JdbcClient db;

    JdbcIdStore(JdbcClient db) { this.db = db; }

    @Override
    public Optional<Issued> findByKey(String requestKey) {
        return db.sql("SELECT id_value, id_type, request_scope FROM identity.id_issued WHERE request_key = ?")
                .param(requestKey)
                .query((rs, i) -> new Issued(rs.getString(1), IdKind.valueOf(rs.getString(2)), rs.getString(3)))
                .optional();
    }

    @Override
    public long next(IdKind kind, String counterScope) {
        // One statement: PostgreSQL locks the counter row, so two callers never read the same value.
        return db.sql("""
                INSERT INTO identity.id_sequence (id_type, scope, last_value) VALUES (?, ?, 1)
                ON CONFLICT (id_type, scope) DO UPDATE SET last_value = id_sequence.last_value + 1
                RETURNING last_value""")
                .params(kind.name(), counterScope).query(Long.class).single();
    }

    @Override
    public boolean save(Issued issued, String counterScope, long seq, String requestKey, String issuedBy) {
        return db.sql("""
                INSERT INTO identity.id_issued (id_value, id_type, scope, request_scope, seq, request_key, issued_by)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (request_key) DO NOTHING""")
                .params(issued.value(), issued.kind().name(), counterScope, issued.requestScope(), seq,
                        requestKey, issuedBy)
                .update() == 1;
    }
}
