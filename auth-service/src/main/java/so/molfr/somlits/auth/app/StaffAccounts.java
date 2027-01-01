package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** Staff accounts with their STAFFDB details: create, view and list. */
@Service
public class StaffAccounts {
    private static final int PAGE = 100;

    public record NewRole(String roleCode, Scope scope, Instant validTo, boolean acting) {}
    public record NewStaff(String fullName, String nationalId, String phone, String office, String job,
                           String issuer, String subject, List<NewRole> roles) {}
    public record Role(UUID assignmentId, String roleCode, ScopeLevel scopeLevel, String scopeCode,
                       Instant validTo, boolean acting) {}
    public record Details(UUID accountId, String kind, String status, String staffNumber, String fullName,
                          String nationalId, String phone, String office, String job, List<Role> roles) {
        public Details withoutNationalId() {
            return new Details(accountId, kind, status, staffNumber, fullName, null, phone, office, job, roles);
        }
    }
    public record Summary(UUID accountId, String status, String staffNumber, String fullName, String office,
                          String job) {}

    private final Accounts accounts;
    private final JdbcClient db;
    private final Clock clock;
    private final AuditClient audit;

    StaffAccounts(Accounts accounts, JdbcClient db, Clock clock, AuditClient audit) {
        this.accounts = accounts;
        this.db = db;
        this.clock = clock;
        this.audit = audit;
    }

    /** Refuses a sign-in, national ID or phone already in use, before a staff number is asked for. */
    public void refuseDuplicates(NewStaff staff) {
        if (exists("SELECT count(*) FROM auth.auth_account WHERE external_issuer = ? AND external_subject = ?",
                staff.issuer(), staff.subject())) {
            throw new ApiException("ACCOUNT_EXISTS", 422, "This sign-in already has an account");
        }
        if (exists("SELECT count(*) FROM auth.staff_profile WHERE national_id = ?", staff.nationalId())) {
            throw new ApiException("NATIONAL_ID_IN_USE", 422, "This national ID already has an account");
        }
        if (exists("SELECT count(*) FROM auth.auth_account WHERE phone = ?", staff.phone())
                || exists("SELECT count(*) FROM auth.staff_profile WHERE phone = ?", staff.phone())) {
            throw new ApiException("PHONE_IN_USE", 422, "This phone already has an account");
        }
    }

    /** Account, details and roles are saved together or not at all. */
    @Transactional
    public UUID create(NewStaff staff, String staffNumber, UUID by) {
        accounts.lockPhone(staff.phone());
        refuseDuplicates(staff);
        UUID id = accounts.linkStaffAccount(null, staff.issuer(), staff.subject());
        try {
            db.sql("""
                    INSERT INTO auth.staff_profile
                    (account_id, staff_number, full_name, national_id, phone, office, job, created_by, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(Arrays.asList(id, staffNumber, staff.fullName(), staff.nationalId(), staff.phone(),
                            staff.office(), staff.job(), by, Timestamp.from(clock.instant())))
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ApiException("ACCOUNT_EXISTS", 422, "An account with these details already exists");
        }
        for (NewRole r : staff.roles()) accounts.grantRole(id, r.roleCode(), r.scope(), r.validTo(), r.acting(), by);
        return id;
    }

    /** Corrects the details and keeps the old ones (FR-UR-96). Roles are changed separately. */
    @Transactional
    public void update(UUID accountId, String fullName, String nationalId, String phone, String office, String job,
                       UUID by) {
        accounts.lockPhone(phone);
        accounts.requireOpen(accountId);
        if (!exists("SELECT count(*) FROM auth.staff_profile WHERE account_id = ?", accountId)) {
            throw new ApiException("NOT_FOUND", 404, "No staff details for this account");
        }
        if (exists("SELECT count(*) FROM auth.staff_profile WHERE national_id = ? AND account_id <> ?",
                nationalId, accountId)) {
            throw new ApiException("NATIONAL_ID_IN_USE", 422, "This national ID already has an account");
        }
        if (accounts.phoneTaken(phone, accountId)) {
            throw new ApiException("PHONE_IN_USE", 422, "This phone already has an account");
        }
        db.sql("""
                INSERT INTO auth.account_history
                (account_id, full_name, national_id, phone, office, job, changed_by, changed_at)
                SELECT account_id, full_name, national_id, phone, office, job, ?, ?
                FROM auth.staff_profile WHERE account_id = ?""")
                .params(by, Timestamp.from(clock.instant()), accountId).update();
        db.sql("""
                UPDATE auth.staff_profile SET full_name = ?, national_id = ?, phone = ?, office = ?, job = ?
                WHERE account_id = ?""")
                .params(fullName, nationalId, phone, office, job, accountId).update();
        audit.record(AuditEvent.of("ACCOUNT_UPDATED").record("ACCOUNT", accountId).build());
    }

    @Transactional
    public Details view(UUID accountId) {
        List<Role> roles = db.sql("""
                SELECT assignment_id, role_code, scope_level, scope_code, valid_to, acting
                FROM auth.role_assignment WHERE account_id = ? AND revoked_at IS NULL ORDER BY valid_from""")
                .param(accountId)
                .query((rs, i) -> new Role(rs.getObject(1, UUID.class), rs.getString(2),
                        ScopeLevel.valueOf(rs.getString(3)), rs.getString(4),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getBoolean(6)))
                .list();
        Details details = db.sql("""
                SELECT a.kind, a.status, s.staff_number, s.full_name, s.national_id,
                       coalesce(s.phone, a.phone), s.office, s.job
                FROM auth.auth_account a LEFT JOIN auth.staff_profile s USING (account_id)
                WHERE a.account_id = ?""")
                .param(accountId)
                .query((rs, i) -> new Details(accountId, rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), roles))
                .optional().orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such account"));
        audit.record(AuditEvent.of("ACCOUNT_VIEWED").record("ACCOUNT", accountId).build());
        return details;
    }

    /** Up to 100 staff accounts in staff number order, starting after the given number. */
    @Transactional
    public List<Summary> page(String after) {
        audit.record(AuditEvent.of("ACCOUNT_LIST_VIEWED").build());
        return db.sql("""
                SELECT a.account_id, a.status, s.staff_number, s.full_name, s.office, s.job
                FROM auth.staff_profile s JOIN auth.auth_account a USING (account_id)
                WHERE s.staff_number > ? ORDER BY s.staff_number LIMIT ?""")
                .params(after, PAGE)
                .query((rs, i) -> new Summary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6)))
                .list();
    }

    public static boolean isFullPage(List<Summary> page) {
        return page.size() == PAGE;
    }

    private boolean exists(String sql, Object... params) {
        return db.sql(sql).params(params).query(Long.class).single() > 0;
    }
}
