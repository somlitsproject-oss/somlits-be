package so.molfr.somlits.approval.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.approval.model.OutboxMessage;
import so.molfr.somlits.approval.util.DbTime;

/** Outcomes waiting to reach the service that asked. */
@Repository
public class OutboxRepository {
    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void add(UUID requestId, String ownerService, String body, Instant now) {
        jdbc.update("INSERT INTO approval.outcome_outbox (request_id, owner_service, body, next_attempt_at) "
                + "VALUES (?, ?, ?, ?)", requestId, ownerService, body, DbTime.toDb(now));
    }

    /** Takes due messages and hides them from other copies of the service until leaseUntil. */
    public List<OutboxMessage> claim(Instant now, Instant leaseUntil, int limit) {
        return jdbc.query("UPDATE approval.outcome_outbox SET next_attempt_at = ? WHERE outbox_id IN ("
                + "SELECT outbox_id FROM approval.outcome_outbox WHERE next_attempt_at <= ? "
                + "ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED) "
                + "RETURNING outbox_id, owner_service, body, attempts",
                (row, number) -> new OutboxMessage(row.getLong("outbox_id"), row.getString("owner_service"),
                        row.getString("body"), row.getInt("attempts")),
                DbTime.toDb(leaseUntil), DbTime.toDb(now), limit);
    }

    public void delete(long id) {
        jdbc.update("DELETE FROM approval.outcome_outbox WHERE outbox_id = ?", id);
    }

    public void retryAt(long id, int attempts, Instant at) {
        jdbc.update("UPDATE approval.outcome_outbox SET attempts = ?, next_attempt_at = ? WHERE outbox_id = ?",
                attempts, DbTime.toDb(at), id);
    }
}
