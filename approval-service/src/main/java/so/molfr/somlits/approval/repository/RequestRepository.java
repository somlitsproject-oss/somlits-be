package so.molfr.somlits.approval.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.DecisionRecord;
import so.molfr.somlits.approval.model.HistoryEntry;
import so.molfr.somlits.approval.model.SummaryItem;
import so.molfr.somlits.approval.util.Cursor;
import so.molfr.somlits.approval.util.DbTime;
import so.molfr.somlits.approval.util.RequestIds;

/**
 * Requests, decisions and history. Every lookup gives the creation time taken from the id,
 * so PostgreSQL reads one monthly partition.
 */
@Repository
public class RequestRepository {
    private static final String BY_ID = " WHERE request_id = ? AND request_created_at = ?";

    private final JdbcTemplate jdbc;

    public RequestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** False when this service already used the key. */
    public boolean insertKey(String ownerService, String requestKey, UUID requestId) {
        return jdbc.update("INSERT INTO approval.request_key VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                ownerService, requestKey, requestId) == 1;
    }

    public UUID findByKey(String ownerService, String requestKey) {
        return jdbc.queryForObject("SELECT request_id FROM approval.request_key "
                + "WHERE owner_service = ? AND request_key = ?", UUID.class, ownerService, requestKey);
    }

    /** False when an open request already exists for this type and subject. */
    public boolean insertOpen(ApprovalRecord record) {
        return jdbc.update("INSERT INTO approval.open_request (request_id, type_code, subject_type, subject_id, "
                + "requester_id, excluded, due_at, round) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                record.getRequestId(), record.getTypeCode(), record.getSubjectType(), record.getSubjectId(),
                record.getRequesterId(), record.getExcluded(), DbTime.toDb(record.getDueAt()), record.getRound()) == 1;
    }

    /** The one-decision lock: only the caller who removes the row may record a decision. */
    public boolean removeOpen(UUID requestId, int round) {
        return jdbc.update("DELETE FROM approval.open_request WHERE request_id = ? AND round = ?",
                requestId, round) == 1;
    }

    public boolean isOpen(UUID requestId) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM approval.open_request WHERE request_id = ?",
                Integer.class, requestId);
        return count != null && count > 0;
    }

    /** Holds the open row until the transaction ends. False when the request is not waiting. */
    public boolean lockOpen(UUID requestId) {
        return !jdbc.queryForList("SELECT 1 FROM approval.open_request WHERE request_id = ? FOR UPDATE",
                requestId).isEmpty();
    }

    /** Waiting requests, oldest due first. */
    public List<SummaryItem> findOpen(boolean overdueOnly, boolean escalatedOnly, Instant now, Cursor after,
                                      int limit) {
        StringBuilder sql = new StringBuilder("SELECT request_id, type_code, subject_type, subject_id, due_at "
                + "FROM approval.open_request o WHERE true");
        List<Object> values = new ArrayList<>();
        if (overdueOnly) {
            sql.append(" AND due_at < ?");
            values.add(DbTime.toDb(now));
        }
        if (escalatedOnly) {
            sql.append(" AND EXISTS (SELECT 1 FROM approval.assignment a "
                    + "WHERE a.request_id = o.request_id AND a.escalated_at IS NOT NULL)");
        }
        if (after != null) {
            sql.append(" AND (due_at, request_id) > (?, ?)");
            values.add(DbTime.toDb(after.getTime()));
            values.add(after.getId());
        }
        sql.append(" ORDER BY due_at, request_id LIMIT ?");
        values.add(limit);
        return jdbc.query(sql.toString(), (row, number) -> {
            UUID id = row.getObject("request_id", UUID.class);
            return new SummaryItem(id, row.getString("type_code"), row.getString("subject_type"),
                    row.getString("subject_id"), "PENDING", RequestIds.timeOf(id), DbTime.read(row, "due_at"));
        }, values.toArray());
    }

    /** Finished requests, newest first. */
    public List<SummaryItem> findCompleted(Cursor before, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM approval.request WHERE status <> 'PENDING'");
        List<Object> values = new ArrayList<>();
        if (before != null) {
            sql.append(" AND (request_created_at, request_id) < (?, ?)");
            values.add(DbTime.toDb(before.getTime()));
            values.add(before.getId());
        }
        sql.append(" ORDER BY request_created_at DESC, request_id DESC LIMIT ?");
        values.add(limit);
        return jdbc.query(sql.toString(), (row, number) -> new SummaryItem(row.getObject("request_id", UUID.class),
                row.getString("type_code"), row.getString("subject_type"), row.getString("subject_id"),
                row.getString("status"), DbTime.read(row, "request_created_at"), DbTime.read(row, "due_at")),
                values.toArray());
    }

    public void insert(ApprovalRecord record) {
        jdbc.update("INSERT INTO approval.request (request_id, request_created_at, type_code, requester_id, "
                + "subject_type, subject_id, district_code, channel, device_id, checks, excluded, status, round, "
                + "due_at, decided_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)",
                record.getRequestId(), DbTime.toDb(record.getCreatedAt()), record.getTypeCode(),
                record.getRequesterId(), record.getSubjectType(), record.getSubjectId(), record.getDistrictCode(),
                record.getChannel(), record.getDeviceId(), record.getChecks(), record.getExcluded(),
                record.getStatus(), record.getRound(), DbTime.toDb(record.getDueAt()),
                DbTime.toDb(record.getDecidedAt()));
    }

    /** Returns null when there is no such request. */
    public ApprovalRecord find(UUID requestId) {
        Instant createdAt = RequestIds.timeOf(requestId);
        if (createdAt == null) {
            return null;
        }
        List<ApprovalRecord> records = jdbc.query("SELECT * FROM approval.request" + BY_ID,
                (row, number) -> toRecord(row), requestId, DbTime.toDb(createdAt));
        if (records.isEmpty()) {
            return null;
        }
        return records.get(0);
    }

    public void markDecided(ApprovalRecord record, String status, Instant at) {
        jdbc.update("UPDATE approval.request SET status = ?, decided_at = ?" + BY_ID,
                status, DbTime.toDb(at), record.getRequestId(), DbTime.toDb(record.getCreatedAt()));
    }

    /** Starts the next round of a returned request. False when it is not returned any more. */
    public boolean reopen(ApprovalRecord record) {
        return jdbc.update("UPDATE approval.request SET status = 'PENDING', round = ?, checks = ?::jsonb, "
                + "due_at = ?, decided_at = NULL" + BY_ID + " AND status = 'RETURNED'",
                record.getRound(), record.getChecks(), DbTime.toDb(record.getDueAt()), record.getRequestId(),
                DbTime.toDb(record.getCreatedAt())) == 1;
    }

    public void insertDecision(ApprovalRecord record, DecisionRecord decision, String deviceId) {
        jdbc.update("INSERT INTO approval.decision (request_id, request_created_at, round, choice, result, "
                + "decided_by, tier, decided_at, device_id, reason, note, override_reason) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                record.getRequestId(), DbTime.toDb(record.getCreatedAt()), decision.getRound(), decision.getChoice(),
                decision.getResult(), decision.getDecidedBy(), decision.getTier(),
                DbTime.toDb(decision.getDecidedAt()), deviceId, decision.getReason(), decision.getNote(),
                decision.getOverrideReason());
    }

    /** Oldest round first. */
    public List<DecisionRecord> findDecisions(ApprovalRecord record) {
        return jdbc.query("SELECT * FROM approval.decision" + BY_ID + " ORDER BY round",
                (row, number) -> new DecisionRecord(row.getInt("round"), row.getString("choice"),
                        row.getString("result"), row.getObject("decided_by", UUID.class), row.getString("tier"),
                        DbTime.read(row, "decided_at"), row.getString("reason"), row.getString("note"),
                        row.getString("override_reason")),
                record.getRequestId(), DbTime.toDb(record.getCreatedAt()));
    }

    public void addHistory(UUID requestId, Instant at, String event, UUID actorId, String detail) {
        jdbc.update("INSERT INTO approval.history (request_id, request_created_at, at, event, actor_id, detail) "
                + "VALUES (?, ?, ?, ?, ?, ?)", requestId, DbTime.toDb(RequestIds.timeOf(requestId)),
                DbTime.toDb(at), event, actorId, detail);
    }

    public List<HistoryEntry> findHistory(ApprovalRecord record) {
        return jdbc.query("SELECT * FROM approval.history" + BY_ID + " ORDER BY history_id",
                (row, number) -> new HistoryEntry(DbTime.read(row, "at"), row.getString("event"),
                        row.getObject("actor_id", UUID.class), row.getString("detail")),
                record.getRequestId(), DbTime.toDb(record.getCreatedAt()));
    }

    private static ApprovalRecord toRecord(ResultSet row) throws SQLException {
        return new ApprovalRecord(row.getObject("request_id", UUID.class), DbTime.read(row, "request_created_at"),
                row.getString("type_code"), row.getObject("requester_id", UUID.class), row.getString("subject_type"),
                row.getString("subject_id"), row.getString("district_code"), row.getString("channel"),
                row.getString("device_id"), row.getString("checks"), row.getString("excluded"),
                row.getString("status"), row.getInt("round"), DbTime.read(row, "due_at"),
                DbTime.read(row, "decided_at"));
    }
}
