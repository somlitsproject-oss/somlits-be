package so.molfr.somlits.approval.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.model.TaskRow;
import so.molfr.somlits.approval.util.DbTime;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.ScopeLevel;

/** Who may see and decide each open request. */
@Repository
public class AssignmentRepository {
    private static final RowMapper<Assignment> ASSIGNMENT = (row, number) -> new Assignment(
            row.getObject("request_id", UUID.class), row.getString("tier"), row.getString("type_code"),
            row.getString("role_code"), ScopeLevel.valueOf(row.getString("scope_level")), row.getString("scope_code"),
            row.getObject("account_id", UUID.class), DbTime.read(row, "active_from"), DbTime.read(row, "due_at"));

    private final JdbcTemplate jdbc;

    public AssignmentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Assignment assignment, Instant remindAt) {
        jdbc.update("INSERT INTO approval.assignment (request_id, tier, type_code, role_code, scope_level, "
                + "scope_code, account_id, active_from, due_at, remind_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                assignment.getRequestId(), assignment.getTier(), assignment.getTypeCode(), assignment.getRoleCode(),
                assignment.getScopeLevel().name(), assignment.getScopeCode(), assignment.getAccountId(),
                DbTime.toDb(assignment.getActiveFrom()), DbTime.toDb(assignment.getDueAt()), DbTime.toDb(remindAt));
    }

    public List<Assignment> find(UUID requestId) {
        return jdbc.query("SELECT * FROM approval.assignment WHERE request_id = ?", ASSIGNMENT, requestId);
    }

    /** Marks and returns reminders that are due; another copy of the service skips the same rows. */
    public List<Assignment> claimReminders(Instant now, int limit) {
        return jdbc.query("UPDATE approval.assignment SET reminded_at = ? WHERE (request_id, tier) IN ("
                + "SELECT request_id, tier FROM approval.assignment "
                + "WHERE reminded_at IS NULL AND remind_at IS NOT NULL AND remind_at <= ? "
                + "ORDER BY remind_at LIMIT ? FOR UPDATE SKIP LOCKED) RETURNING *",
                ASSIGNMENT, DbTime.toDb(now), DbTime.toDb(now), limit);
    }

    /** Marks and returns backups whose turn has come. */
    public List<Assignment> claimEscalations(Instant now, int limit) {
        return jdbc.query("UPDATE approval.assignment SET escalated_at = ? WHERE (request_id, tier) IN ("
                + "SELECT request_id, tier FROM approval.assignment "
                + "WHERE escalated_at IS NULL AND tier <> 'PRIMARY' AND active_from <= ? "
                + "ORDER BY active_from LIMIT ? FOR UPDATE SKIP LOCKED) RETURNING *",
                ASSIGNMENT, DbTime.toDb(now), DbTime.toDb(now), limit);
    }

    /** The new primary approver may act at once. */
    public void reassign(UUID requestId, String roleCode, UUID accountId, Instant now) {
        jdbc.update("UPDATE approval.assignment SET role_code = ?, account_id = ?, active_from = ?, "
                + "reminded_at = NULL WHERE request_id = ? AND tier = 'PRIMARY'",
                roleCode, accountId, DbTime.toDb(now), requestId);
    }

    public void deleteAll(UUID requestId) {
        jdbc.update("DELETE FROM approval.assignment WHERE request_id = ?", requestId);
    }

    /** The open requests one role of the caller reaches, oldest due date first, after the cursor. */
    public List<TaskRow> findTasks(Grant grant, UUID accountId, String typeCode, Instant afterDue, UUID afterId,
                                   int limit) {
        StringBuilder sql = new StringBuilder("SELECT a.request_id, a.type_code, a.tier, a.active_from, a.due_at, "
                + "o.subject_type, o.subject_id, o.requester_id, o.excluded, o.round FROM approval.assignment a "
                + "JOIN approval.open_request o ON o.request_id = a.request_id "
                + "WHERE a.role_code = ? AND (a.account_id IS NULL OR a.account_id = ?)");
        List<Object> values = new ArrayList<>();
        values.add(grant.roleCode());
        values.add(accountId);
        ScopeLevel level = grant.scope().level();
        String code = grant.scope().code();
        if (level == ScopeLevel.REGION) {
            // District codes start with the region code; ':' sorts just after '9'.
            sql.append(" AND a.scope_level IN ('REGION', 'DISTRICT') AND a.scope_code >= ? AND a.scope_code < ?");
            values.add(code);
            values.add(code + ":");
        } else if (level != ScopeLevel.NATIONAL) {
            // shortcut: a STATE role sees state-level work only; add its regions with the first state approver.
            sql.append(" AND a.scope_level = ? AND a.scope_code = ?");
            values.add(level.name());
            values.add(code);
        }
        if (typeCode != null) {
            sql.append(" AND a.type_code = ?");
            values.add(typeCode);
        }
        if (afterDue != null) {
            sql.append(" AND (a.due_at, a.request_id) > (?, ?)");
            values.add(DbTime.toDb(afterDue));
            values.add(afterId);
        }
        sql.append(" ORDER BY a.due_at, a.request_id LIMIT ?");
        values.add(limit);
        return jdbc.query(sql.toString(), (row, number) -> new TaskRow(row.getObject("request_id", UUID.class),
                row.getString("type_code"), row.getString("tier"), row.getString("subject_type"),
                row.getString("subject_id"), row.getObject("requester_id", UUID.class), row.getString("excluded"),
                DbTime.read(row, "active_from"), DbTime.read(row, "due_at"), row.getInt("round")), values.toArray());
    }
}
