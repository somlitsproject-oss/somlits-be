package so.molfr.somlits.sync.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.sync.model.StoredReceipt;
import so.molfr.somlits.sync.util.DbTime;

/** Records as they arrive: one receipt each, their content, and the waiting queue. */
@Repository
public class ReceiptRepository {
    private final JdbcTemplate jdbc;

    public ReceiptRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** False when this tablet has already sent the sync ID. */
    public boolean add(String device, UUID uploadedBy, UUID syncId, String type, String hash, String tempNumber, String flags,
                       Instant capturedAt, Instant receivedAt) {
        return jdbc.update("INSERT INTO sync.receipt (device, uploaded_by, sync_id, record_type, content_hash, status, "
                        + "temp_number, flags, captured_at, received_at) VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?) "
                        + "ON CONFLICT DO NOTHING",
                device, uploadedBy, syncId, type, hash, tempNumber, flags, DbTime.toDb(capturedAt), DbTime.toDb(receivedAt)) == 1;
    }

    public StoredReceipt find(String device, UUID syncId) {
        List<StoredReceipt> found = jdbc.query(
                "SELECT content_hash, status, code FROM sync.receipt WHERE device = ? AND sync_id = ?",
                (row, number) -> new StoredReceipt(row.getString(1), row.getString(2), row.getString(3)),
                device, syncId);
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    /** True when another record has this number. A refused one gives it up, so it can be corrected. */
    public boolean temporaryNumberTaken(String device, String tempNumber, UUID syncId) {
        return !jdbc.queryForList("SELECT 1 FROM sync.receipt WHERE device = ? AND temp_number = ? "
                + "AND sync_id <> ? AND status <> 'FAILED' LIMIT 1", device, tempNumber, syncId).isEmpty();
    }

    public void queue(String device, UUID officerId, String district, UUID syncId, boolean priority, String body, Instant capturedAt,
                      Instant receivedAt) {
        jdbc.update("INSERT INTO sync.content (device, sync_id, received_at, body) VALUES (?, ?, ?, ?)",
                device, syncId, DbTime.toDb(receivedAt), body);
        jdbc.update("INSERT INTO sync.queue (device, sync_id, priority, officer_id, district, captured_at, "
                        + "received_at) VALUES (?, ?, ?, ?, ?, ?, ?)", device, syncId, priority,
                officerId, district, DbTime.toDb(capturedAt), DbTime.toDb(receivedAt));
    }

    /** Wakes the worker for this tablet. */
    public void wake(String device, Instant now) {
        jdbc.update("INSERT INTO sync.work (device, next_at) VALUES (?, ?) "
                + "ON CONFLICT (device) DO UPDATE SET next_at = EXCLUDED.next_at, tries = 0", device, DbTime.toDb(now));
    }
}
