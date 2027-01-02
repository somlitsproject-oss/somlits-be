package so.molfr.somlits.sync.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.sync.model.QueuedRecord;
import so.molfr.somlits.sync.model.SyncResult;
import so.molfr.somlits.sync.util.DbTime;

/** What the workers read and write, and what comes of each record. */
@Repository
public class QueueRepository {
    private final JdbcTemplate jdbc;

    public QueueRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Takes tablets with waiting records for one worker until the lease ends. */
    public List<String> claim(Instant now, Instant leaseUntil, int limit) {
        return jdbc.queryForList("UPDATE sync.work SET lease_until = ? WHERE device IN (SELECT device FROM sync.work "
                        + "WHERE next_at <= ? AND (lease_until IS NULL OR lease_until <= ?) ORDER BY next_at LIMIT ? "
                        + "FOR UPDATE SKIP LOCKED) RETURNING device", String.class,
                DbTime.toDb(leaseUntil), DbTime.toDb(now), DbTime.toDb(now), limit);
    }

    public List<QueuedRecord> waiting(String device, int limit) {
        return jdbc.query("SELECT q.ordinal, q.sync_id, r.record_type, r.temp_number, r.flags, q.officer_id, "
                        + "q.district, q.captured_at, q.received_at, c.body FROM sync.queue q "
                        + "JOIN sync.receipt r ON r.device = q.device AND r.sync_id = q.sync_id "
                        + "JOIN sync.content c ON c.received_at = q.received_at AND c.device = q.device "
                        + "AND c.sync_id = q.sync_id "
                        + "WHERE q.device = ? ORDER BY q.priority DESC, q.attempts, q.captured_at, q.ordinal LIMIT ?",
                (row, index) -> record(row, index), device, limit);
    }

    /** False when another worker has already decided it. */
    public boolean decide(String device, UUID syncId, String status, OwnerAnswer answer, Instant now) {
        return jdbc.update("UPDATE sync.receipt SET status = ?, code = ?, reason = ?, permanent_number = ?, "
                        + "decided_at = ?, result_seq = nextval('sync.result_seq') "
                        + "WHERE device = ? AND sync_id = ? AND status = 'PENDING'",
                status, answer.getCode(), answer.getReason(), answer.getPermanentNumber(), DbTime.toDb(now),
                device, syncId) == 1;
    }

    public void failed(long ordinal) {
        jdbc.update("UPDATE sync.queue SET attempts = attempts + 1 WHERE ordinal = ?", ordinal);
    }

    public void remove(long ordinal) {
        jdbc.update("DELETE FROM sync.queue WHERE ordinal = ?", ordinal);
    }

    public void keepRejected(String device, UUID syncId, String body, Instant now) {
        jdbc.update("INSERT INTO sync.rejected_content (device, sync_id, body, rejected_at) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT DO NOTHING", device, syncId, body, DbTime.toDb(now));
    }

    public void link(String tempNumber, String permanentNumber, String device, UUID syncId, Instant now) {
        jdbc.update("INSERT INTO sync.tmp_link (temp_number, permanent_number, device, sync_id, linked_at) "
                        + "VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                tempNumber, permanentNumber, device, syncId, DbTime.toDb(now));
    }

    public String permanentNumber(String tempNumber) {
        return first(jdbc.queryForList("SELECT permanent_number FROM sync.tmp_link WHERE temp_number = ?",
                String.class, tempNumber));
    }

    /** True when the record that was to get this temporary number was refused, and none is still waiting. */
    public boolean refused(String device, String tempNumber) {
        List<String> statuses = jdbc.queryForList(
                "SELECT status FROM sync.receipt WHERE device = ? AND temp_number = ?", String.class,
                device, tempNumber);
        return !statuses.isEmpty() && !statuses.contains("PENDING") && !statuses.contains("SYNCED");
    }

    /** Locks the tablet's work row, so an upload cannot slip in between the checks that follow. */
    public int tries(String device) {
        List<Integer> found = jdbc.queryForList("SELECT tries FROM sync.work WHERE device = ? FOR UPDATE",
                Integer.class, device);
        if (found.isEmpty()) {
            return 0;
        }
        return found.get(0);
    }

    public boolean hasWaiting(String device) {
        return !jdbc.queryForList("SELECT 1 FROM sync.queue WHERE device = ? LIMIT 1", device).isEmpty();
    }

    public void finish(String device) {
        jdbc.update("DELETE FROM sync.work WHERE device = ?", device);
    }

    /** An upload that arrived after the claim keeps its own, earlier, wake time. */
    public void later(String device, Instant claimedAt, Instant nextAt, int tries) {
        jdbc.update("UPDATE sync.work SET lease_until = NULL, "
                        + "next_at = CASE WHEN next_at <= ? THEN ? ELSE next_at END, tries = ? WHERE device = ?",
                DbTime.toDb(claimedAt), DbTime.toDb(nextAt), tries, device);
    }

    public List<SyncResult> results(String device, UUID uploadedBy, long after, int limit) {
        return jdbc.query("SELECT sync_id, status, code, reason, temp_number, permanent_number, flags, result_seq "
                        + "FROM sync.receipt WHERE device = ? AND uploaded_by = ? AND result_seq > ? "
                        + "ORDER BY result_seq LIMIT ?",
                (row, number) -> new SyncResult(row.getObject("sync_id", UUID.class), row.getString("status"),
                        row.getString("code"), row.getString("reason"), row.getString("temp_number"),
                        row.getString("permanent_number"), row.getString("flags"), row.getLong("result_seq")),
                device, uploadedBy, after, limit);
    }

    private static String first(List<String> found) {
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    private static QueuedRecord record(ResultSet row, int number) throws SQLException {
        return new QueuedRecord(row.getLong("ordinal"), row.getObject("sync_id", UUID.class),
                row.getString("record_type"), row.getString("temp_number"), row.getString("flags"),
                row.getObject("officer_id", UUID.class), row.getString("district"),
                DbTime.read(row, "captured_at"), DbTime.read(row, "received_at"), row.getString("body"));
    }
}
