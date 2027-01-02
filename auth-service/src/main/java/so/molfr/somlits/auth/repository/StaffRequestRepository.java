package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.StaffRequestRecord;
import so.molfr.somlits.auth.util.DbTime;

/** The staff_request table. */
@Repository
public class StaffRequestRepository {
    private static final RowMapper<StaffRequestRecord> RECORD = (row, number) -> new StaffRequestRecord(
            row.getObject("request_id", UUID.class), row.getObject("approval_id", UUID.class),
            row.getObject("requested_by", UUID.class), row.getString("status"), row.getInt("round"),
            row.getString("details"), row.getObject("account_id", UUID.class), row.getString("reason"));

    private final JdbcTemplate jdbc;

    public StaffRequestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** False when this sign-in already has an open request. */
    public boolean insert(UUID requestId, UUID requestedBy, String entraObjectId, String details, Instant now) {
        return jdbc.update("INSERT INTO auth.staff_request (request_id, requested_by, status, round, "
                + "entra_object_id, details, created_at, updated_at) VALUES (?, ?, 'PENDING', 1, ?, ?::jsonb, ?, ?) "
                + "ON CONFLICT DO NOTHING", requestId, requestedBy, entraObjectId, details,
                DbTime.toTimestamp(now), DbTime.toTimestamp(now)) == 1;
    }

    /**
     * The caller's own request that the approval service never answered for, with the new details. Null when
     * there is none. Sending it again under the same id cannot raise a second approval.
     */
    public UUID takeUnsent(String entraObjectId, UUID requestedBy, String details, Instant now) {
        List<UUID> ids = jdbc.query("UPDATE auth.staff_request SET details = ?::jsonb, updated_at = ? "
                + "WHERE entra_object_id = ? AND requested_by = ? AND status = 'PENDING' AND approval_id IS NULL "
                + "RETURNING request_id", (row, number) -> row.getObject("request_id", UUID.class),
                details, DbTime.toTimestamp(now), entraObjectId, requestedBy);
        if (ids.isEmpty()) {
            return null;
        }
        return ids.get(0);
    }

    /** The approval service has this round. */
    public void markSent(UUID requestId, UUID approvalId) {
        jdbc.update("UPDATE auth.staff_request SET approval_id = ?, sent = true WHERE request_id = ?",
                approvalId, requestId);
    }

    /** Returns null when there is no such request. */
    public StaffRequestRecord find(UUID requestId) {
        return first(jdbc.query("SELECT * FROM auth.staff_request WHERE request_id = ?", RECORD, requestId));
    }

    /** Holds the row until the transaction ends, so one outcome is applied at a time. */
    public StaffRequestRecord lock(UUID requestId) {
        return first(jdbc.query("SELECT * FROM auth.staff_request WHERE request_id = ? FOR UPDATE",
                RECORD, requestId));
    }

    public void finish(UUID requestId, String status, UUID accountId, String reason, Instant now) {
        jdbc.update("UPDATE auth.staff_request SET status = ?, account_id = ?, reason = ?, updated_at = ? "
                + "WHERE request_id = ?", status, accountId, reason, DbTime.toTimestamp(now), requestId);
    }

    /**
     * Starts the next round of a returned request, or takes a correction again when the approval service never
     * answered for it. False otherwise.
     */
    public boolean reopen(UUID requestId, String entraObjectId, String details, Instant now) {
        return jdbc.update("UPDATE auth.staff_request SET "
                + "round = CASE WHEN status = 'RETURNED' THEN round + 1 ELSE round END, status = 'PENDING', "
                + "sent = false, entra_object_id = ?, details = ?::jsonb, updated_at = ? WHERE request_id = ? "
                + "AND (status = 'RETURNED' OR status = 'PENDING' AND NOT sent AND approval_id IS NOT NULL)",
                entraObjectId, details, DbTime.toTimestamp(now), requestId) == 1;
    }

    private static StaffRequestRecord first(List<StaffRequestRecord> records) {
        if (records.isEmpty()) {
            return null;
        }
        return records.get(0);
    }
}
