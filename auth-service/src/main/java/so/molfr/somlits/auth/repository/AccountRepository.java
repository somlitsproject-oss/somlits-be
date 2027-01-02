package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.AccessAccount;
import so.molfr.somlits.auth.model.AccountKind;
import so.molfr.somlits.auth.model.AccountStatus;
import so.molfr.somlits.auth.model.PinAccount;
import so.molfr.somlits.auth.util.DbTime;

/** The auth_account table. */
@Repository
public class AccountRepository {
    private static final String ACCESS_COLUMNS = "SELECT account_id, status, valid_until FROM auth.auth_account ";

    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertPinAccount(UUID id, AccountKind kind, String phone, UUID personRef, Instant now) {
        jdbc.update("INSERT INTO auth.auth_account (account_id, kind, phone, person_ref, status, created_at) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE', ?)",
                id, kind.name(), phone, personRef, DbTime.toTimestamp(now));
    }

    public void insertStaffAccount(UUID id, String issuer, String subject, UUID personRef, Instant now) {
        jdbc.update("INSERT INTO auth.auth_account "
                + "(account_id, kind, external_issuer, external_subject, person_ref, status, created_at) "
                + "VALUES (?, 'STAFF', ?, ?, ?, 'ACTIVE', ?)",
                id, issuer, subject, personRef, DbTime.toTimestamp(now));
    }

    /**
     * Owner and staff phones sit in two tables, so whoever uses a number first holds this lock until
     * the transaction ends.
     */
    public void lockPhone(String phone) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", phone);
    }

    public boolean exists(UUID accountId) {
        return count("SELECT count(*) FROM auth.auth_account WHERE account_id = ?", accountId) > 0;
    }

    public boolean phoneExists(String phone) {
        return count("SELECT count(*) FROM auth.auth_account WHERE phone = ?", phone) > 0;
    }

    public boolean signInExists(String issuer, String subject) {
        return count("SELECT count(*) FROM auth.auth_account WHERE external_issuer = ? AND external_subject = ?",
                issuer, subject) > 0;
    }

    /** True when another account, owner or staff, already uses this phone. */
    public boolean phoneTakenByOther(String phone, UUID except) {
        return count("SELECT (SELECT count(*) FROM auth.auth_account WHERE phone = ? AND account_id <> ?) "
                + "+ (SELECT count(*) FROM auth.staff_profile WHERE phone = ? AND account_id <> ?)",
                phone, except, phone, except) > 0;
    }

    /** Returns null when there is no such account. */
    public UUID findPinAccountId(String phone, UUID personRef, AccountKind kind) {
        return firstId("SELECT account_id FROM auth.auth_account WHERE phone = ? AND person_ref = ? AND kind = ?",
                phone, personRef, kind.name());
    }

    /** Returns null when there is no such account. */
    public UUID findStaffAccountId(String issuer, String subject) {
        return firstId("SELECT account_id FROM auth.auth_account WHERE external_issuer = ? AND external_subject = ?",
                issuer, subject);
    }

    /** Locks the account until the transaction ends. Returns null when there is none. */
    public AccountStatus lockById(UUID accountId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT kind, status FROM auth.auth_account WHERE account_id = ? FOR UPDATE", accountId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new AccountStatus((String) row.get("kind"), (String) row.get("status"));
    }

    /** Locks the account and returns its status now; ENDED means its end date has passed. */
    public String lockStatus(UUID accountId, Instant now) {
        return jdbc.queryForObject("SELECT CASE WHEN status = 'ACTIVE' AND valid_until <= ? THEN 'ENDED' "
                + "ELSE status END FROM auth.auth_account WHERE account_id = ? FOR NO KEY UPDATE",
                String.class, DbTime.toTimestamp(now), accountId);
    }

    /** For our own tokens. Staff accounts are left out: phone and PIN must never speak for them (no MFA). */
    public AccessAccount findForOwnToken(String accountId) {
        return accessAccount(ACCESS_COLUMNS + "WHERE account_id = ?::uuid AND kind <> 'STAFF'", accountId);
    }

    public AccessAccount findForStaffSignIn(String issuer, String subject) {
        return accessAccount(ACCESS_COLUMNS + "WHERE external_issuer = ? AND external_subject = ?", issuer, subject);
    }

    public PinAccount findByPhone(String phone) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT account_id, pin_hash, status FROM auth.auth_account WHERE phone = ?", phone);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new PinAccount((UUID) row.get("account_id"), (String) row.get("pin_hash"), (String) row.get("status"));
    }

    /** The phone of an active owner or keeper account, or null. */
    public String findActivePinAccountPhone(UUID accountId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT phone FROM auth.auth_account "
                + "WHERE account_id = ? AND kind <> 'STAFF' AND status = 'ACTIVE'", accountId);
        if (rows.isEmpty()) {
            return null;
        }
        return (String) rows.get(0).get("phone");
    }

    public void setStatus(UUID accountId, String status) {
        jdbc.update("UPDATE auth.auth_account SET status = ? WHERE account_id = ?", status, accountId);
    }

    public void setValidUntil(UUID accountId, Instant validUntil) {
        jdbc.update("UPDATE auth.auth_account SET valid_until = ? WHERE account_id = ?",
                DbTime.toTimestamp(validUntil), accountId);
    }

    public void setPhone(UUID accountId, String phone) {
        jdbc.update("UPDATE auth.auth_account SET phone = ? WHERE account_id = ?", phone, accountId);
    }

    /** Returns the account that got the PIN, or null when no account has this phone. */
    public UUID setPinHash(String phone, String pinHash) {
        return firstId("UPDATE auth.auth_account SET pin_hash = ? WHERE phone = ? RETURNING account_id",
                pinHash, phone);
    }

    public void keepOldPhone(UUID accountId, Instant now) {
        jdbc.update("INSERT INTO auth.account_history (account_id, phone, changed_by, changed_at) "
                + "SELECT account_id, phone, ?, ? FROM auth.auth_account WHERE account_id = ?",
                accountId, DbTime.toTimestamp(now), accountId);
    }

    private AccessAccount accessAccount(String sql, Object... params) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, params);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new AccessAccount((UUID) row.get("account_id"), (String) row.get("status"),
                DbTime.toInstant(row.get("valid_until")));
    }

    private UUID firstId(String sql, Object... params) {
        List<UUID> ids = jdbc.queryForList(sql, UUID.class, params);
        if (ids.isEmpty()) {
            return null;
        }
        return ids.get(0);
    }

    private long count(String sql, Object... params) {
        return jdbc.queryForObject(sql, Long.class, params);
    }
}
