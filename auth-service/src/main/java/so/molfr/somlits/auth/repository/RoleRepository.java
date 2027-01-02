package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.DatedGrant;
import so.molfr.somlits.auth.model.RoleAssignment;
import so.molfr.somlits.auth.model.StaffRole;
import so.molfr.somlits.auth.util.DbTime;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** The role_assignment table. */
@Repository
public class RoleRepository {
    private final JdbcTemplate jdbc;

    public RoleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID id, UUID accountId, String roleCode, Scope scope, Instant validFrom, Instant validTo,
                       UUID grantedBy, boolean acting) {
        jdbc.update("INSERT INTO auth.role_assignment "
                + "(assignment_id, account_id, role_code, scope_level, scope_code, valid_from, valid_to, granted_by, acting) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, accountId, roleCode, scope.level().name(), scope.code(), DbTime.toTimestamp(validFrom),
                DbTime.toTimestamp(validTo), grantedBy, acting);
    }

    public List<String> findActiveRoleCodes(UUID accountId, Instant now) {
        return jdbc.queryForList("SELECT role_code FROM auth.role_assignment "
                + "WHERE account_id = ? AND revoked_at IS NULL AND (valid_to IS NULL OR valid_to > ?)",
                String.class, accountId, DbTime.toTimestamp(now));
    }

    /** Holders of the role for exactly this area or a wider one. */
    public List<UUID> findHolders(String roleCode, ScopeLevel level, String code, Instant now) {
        // shortcut: state-wide holders are not counted for a district; add them with the first state approver.
        String region = code;
        if (level == ScopeLevel.DISTRICT) {
            region = code.substring(0, 2);
        }
        return jdbc.queryForList("SELECT DISTINCT r.account_id FROM auth.role_assignment r "
                + "JOIN auth.auth_account a ON a.account_id = r.account_id "
                + "WHERE r.role_code = ? AND r.revoked_at IS NULL AND r.valid_from <= ? "
                + "AND (r.valid_to IS NULL OR r.valid_to > ?) AND a.status = 'ACTIVE' "
                + "AND (r.scope_level = 'NATIONAL' OR (r.scope_level = ? AND r.scope_code = ?) "
                + "OR (r.scope_level = 'REGION' AND r.scope_code = ?)) LIMIT 100",
                UUID.class, roleCode, DbTime.toTimestamp(now), DbTime.toTimestamp(now), level.name(), code, region);
    }

    /** Returns null when there is no such assignment or it was already revoked. */
    public RoleAssignment findAssignment(UUID assignmentId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT account_id, role_code, scope_level, scope_code FROM auth.role_assignment "
                + "WHERE assignment_id = ? AND revoked_at IS NULL", assignmentId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new RoleAssignment(assignmentId, (UUID) row.get("account_id"), (String) row.get("role_code"),
                toScope(row));
    }

    /** A role with no end date for exactly this area, or null. */
    public UUID findOpenEndedAssignment(UUID accountId, String roleCode, Scope scope) {
        List<UUID> ids = jdbc.queryForList("SELECT assignment_id FROM auth.role_assignment "
                + "WHERE account_id = ? AND role_code = ? AND scope_level = ? AND scope_code = ? "
                + "AND revoked_at IS NULL AND valid_to IS NULL",
                UUID.class, accountId, roleCode, scope.level().name(), scope.code());
        if (ids.isEmpty()) {
            return null;
        }
        return ids.get(0);
    }

    /** Returns false when it was already revoked. */
    public boolean revoke(UUID assignmentId, UUID revokedBy, Instant now) {
        int rowsChanged = jdbc.update("UPDATE auth.role_assignment SET revoked_at = ?, revoked_by = ? "
                + "WHERE assignment_id = ? AND revoked_at IS NULL",
                DbTime.toTimestamp(now), revokedBy, assignmentId);
        return rowsChanged > 0;
    }

    public List<Scope> findScopes(UUID accountId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT scope_level, scope_code FROM auth.role_assignment "
                + "WHERE account_id = ? AND revoked_at IS NULL", accountId);
        List<Scope> scopes = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            scopes.add(toScope(row));
        }
        return scopes;
    }

    /** Roles that have started. Their end dates are checked by the caller. */
    public List<DatedGrant> findStartedGrants(UUID accountId, Instant now) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT role_code, scope_level, scope_code, valid_to FROM auth.role_assignment "
                + "WHERE account_id = ? AND revoked_at IS NULL AND valid_from <= ?",
                accountId, DbTime.toTimestamp(now));
        List<DatedGrant> grants = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Grant grant = new Grant((String) row.get("role_code"), toScope(row));
            grants.add(new DatedGrant(grant, DbTime.toInstant(row.get("valid_to"))));
        }
        return grants;
    }

    /** The roles shown on a staff member's page. */
    public List<StaffRole> findStaffRoles(UUID accountId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT assignment_id, role_code, scope_level, scope_code, valid_to, acting "
                + "FROM auth.role_assignment WHERE account_id = ? AND revoked_at IS NULL ORDER BY valid_from",
                accountId);
        List<StaffRole> roles = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            roles.add(new StaffRole((UUID) row.get("assignment_id"), (String) row.get("role_code"),
                    ScopeLevel.valueOf((String) row.get("scope_level")), (String) row.get("scope_code"),
                    DbTime.toInstant(row.get("valid_to")), (Boolean) row.get("acting")));
        }
        return roles;
    }

    public boolean nationalAdminExists() {
        long admins = jdbc.queryForObject("SELECT count(*) FROM auth.role_assignment "
                + "WHERE role_code = 'R21' AND scope_level = 'NATIONAL' AND revoked_at IS NULL", Long.class);
        return admins > 0;
    }

    /** Held until the transaction ends, so two copies of the service cannot both make the first admin. */
    public void lockFirstAdmin() {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext('first-admin'))");
    }

    private static Scope toScope(Map<String, Object> row) {
        ScopeLevel level = ScopeLevel.valueOf((String) row.get("scope_level"));
        return new Scope(level, (String) row.get("scope_code"));
    }
}
