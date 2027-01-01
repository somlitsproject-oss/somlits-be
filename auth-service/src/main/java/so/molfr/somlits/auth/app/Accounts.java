package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.auth.api.AccountClient;
import so.molfr.somlits.auth.api.AccountKind;
import so.molfr.somlits.auth.infra.Tokens;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/** Accounts and roles, and the answer to "what may this user do, and where?". */
@Service
public class Accounts implements AccountClient, AccessClient {
    private static final Duration CACHE = Duration.ofSeconds(60);

    /** Roles the BRS puts on the Farmers Portal, which signs in with phone and PIN. All others are for staff. */
    private static final Set<String> PIN_ROLES = Set.of("R01", "R01A", "R07");

    /** The role codes the BRS defines. */
    private static final Set<String> ROLES = Set.of(("R01 R01A R02 R02A R03 R03A R04 R05 R05A R06 R07 R08 R08A R09 "
            + "R10 R10A R11 R11A R12 R13 R14 R15 R16 R17 R18 R19 R20 R21 R22 R23 R24 R25 R25A R26 R27 R27A R28 "
            + "R28A R29 R31 R32 DPO").split(" "));
    private static final int MAX_REASON = 500;

    public record Assignment(UUID assignmentId, UUID accountId, String roleCode, Scope scope) {}
    public record Found(UUID accountId, boolean created) {}

    private record Dated(Grant grant, Instant validTo) {}
    private record Cached(UUID accountId, boolean active, Instant validUntil, List<Dated> grants, Instant loaded) {}

    private final JdbcClient db;
    private final Clock clock;
    private final AuditClient audit;
    private final Set<String> forbiddenPairs;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    Accounts(JdbcClient db, Clock clock, AuditClient audit,
             @Value("${somlits.auth.forbidden-role-pairs:}") Set<String> forbiddenPairs) {
        this.db = db;
        this.clock = clock;
        this.audit = audit;
        this.forbiddenPairs = forbiddenPairs;
    }

    @Override
    @Transactional
    public UUID createPinAccount(UUID personRef, String phone, AccountKind kind) {
        if (kind == AccountKind.STAFF) throw new IllegalArgumentException("Staff sign in through Entra ID");
        UUID id = UUID.randomUUID();
        String number = SignIn.phone(phone);
        lockPhone(number);
        if (staffPhoneTaken(number)) throw new ApiException("PHONE_IN_USE", 422, "This phone already has an account");
        try {
            db.sql("""
                    INSERT INTO auth.auth_account (account_id, kind, phone, person_ref, status, created_at)
                    VALUES (?, ?, ?, ?, 'ACTIVE', ?)""")
                    .params(Arrays.asList(id, kind.name(), number, personRef, Timestamp.from(clock.instant())))
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ApiException("ACCOUNT_EXISTS", 422, "This phone already has an account");
        }
        audit.record(AuditEvent.of("ACCOUNT_CREATED").record("ACCOUNT", id).build());
        return id;
    }

    /** Owner and staff phones sit in two tables, so whoever uses a number first holds this lock until commit. */
    void lockPhone(String phone) {
        db.sql("SELECT pg_advisory_xact_lock(hashtext(?))").param(phone).query((rs, i) -> 0).single();
    }

    private boolean staffPhoneTaken(String phone) {
        return db.sql("SELECT count(*) FROM auth.staff_profile WHERE phone = ?").param(phone)
                .query(Long.class).single() > 0;
    }

    /** Safe to repeat: the same person, phone and kind give back the account made before. */
    @Transactional
    public Found findOrCreatePinAccount(UUID personRef, String phone, AccountKind kind) {
        String number = SignIn.phone(phone);
        lockPhone(number);
        Optional<UUID> existing = db.sql("SELECT account_id FROM auth.auth_account WHERE phone = ? AND person_ref = ? AND kind = ?")
                .params(number, personRef, kind.name()).query(UUID.class).optional();
        if (existing.isPresent()) return new Found(existing.get(), false);
        return new Found(createPinAccount(personRef, number, kind), true);
    }

    @Override
    @Transactional
    public UUID linkStaffAccount(UUID personRef, String issuer, String subject) {
        UUID id = UUID.randomUUID();
        try {
            db.sql("""
                    INSERT INTO auth.auth_account
                    (account_id, kind, external_issuer, external_subject, person_ref, status, created_at)
                    VALUES (?, 'STAFF', ?, ?, ?, 'ACTIVE', ?)""")
                    .params(Arrays.asList(id, issuer, subject, personRef, Timestamp.from(clock.instant())))
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ApiException("ACCOUNT_EXISTS", 422, "This sign-in already has an account");
        }
        audit.record(AuditEvent.of("ACCOUNT_CREATED").record("ACCOUNT", id).build());
        return id;
    }

    @Override
    @Transactional
    public UUID grantRole(UUID accountId, String roleCode, Scope scope, Instant validTo, UUID grantedBy) {
        return grantRole(accountId, roleCode, scope, validTo, false, grantedBy);
    }

    /** An acting role is temporary cover, so it must say when it ends (FR-UR-95). */
    @Transactional
    public UUID grantRole(UUID accountId, String roleCode, Scope scope, Instant validTo, boolean acting,
                          UUID grantedBy) {
        if (acting && validTo == null) throw new ApiException("BAD_VALUE", 422, "An acting role needs an end date");
        if (roleCode == null || !ROLES.contains(roleCode)) {
            throw new ApiException("BAD_VALUE", 422, "Unknown role code");
        }
        requireArea(scope);
        if (validTo != null && !validTo.isAfter(clock.instant())) {
            throw new ApiException("BAD_VALUE", 422, "The end date is already past");
        }
        if (accountId.equals(grantedBy)) throw new ApiException("SELF_GRANT", 422, "Nobody gives a role to themselves");
        // Two parallel grants to one account queue here, so they cannot both pass the pair check.
        String kind = requireOpen(accountId);
        if (!AccountKind.STAFF.name().equals(kind) && !PIN_ROLES.contains(roleCode)) {
            throw new ApiException("ROLE_NOT_ALLOWED", 422, roleCode + " is for staff accounts only");
        }
        for (String held : activeRoles(accountId)) {
            if (forbiddenPairs.contains(held + ":" + roleCode) || forbiddenPairs.contains(roleCode + ":" + held)) {
                throw new ApiException("ROLE_CONFLICT", 422, held + " and " + roleCode + " break separation of duties");
            }
        }
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        db.sql("""
                INSERT INTO auth.role_assignment
                (assignment_id, account_id, role_code, scope_level, scope_code, valid_from, valid_to, granted_by, acting)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(Arrays.asList(id, accountId, roleCode, scope.level().name(), scope.code(), Timestamp.from(now),
                        validTo == null ? null : Timestamp.from(validTo), grantedBy, acting))
                .update();
        audit.record(AuditEvent.of("ROLE_GRANTED").record("ACCOUNT", accountId)
                .change(null, "{\"role\":\"" + roleCode + "\",\"level\":\"" + scope.level() + "\"}").build());
        forget();
        return id;
    }

    private List<String> activeRoles(UUID accountId) {
        return db.sql("""
                SELECT role_code FROM auth.role_assignment
                WHERE account_id = ? AND revoked_at IS NULL AND (valid_to IS NULL OR valid_to > ?)""")
                .params(accountId, Timestamp.from(clock.instant())).query(String.class).list();
    }

    public Assignment assignment(UUID assignmentId) {
        return db.sql("""
                SELECT account_id, role_code, scope_level, scope_code FROM auth.role_assignment
                WHERE assignment_id = ? AND revoked_at IS NULL""").param(assignmentId)
                .query((rs, i) -> new Assignment(assignmentId, rs.getObject(1, UUID.class), rs.getString(2),
                        new Scope(ScopeLevel.valueOf(rs.getString(3)), rs.getString(4))))
                .optional().orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such role assignment"));
    }

    @Override
    @Transactional
    public void revokeRole(UUID assignmentId, UUID revokedBy) {
        Assignment a = assignment(assignmentId);
        if (db.sql("""
                UPDATE auth.role_assignment SET revoked_at = ?, revoked_by = ?
                WHERE assignment_id = ? AND revoked_at IS NULL""")
                .params(Arrays.asList(Timestamp.from(clock.instant()), revokedBy, assignmentId)).update() == 0) {
            throw new ApiException("NOT_FOUND", 404, "No such role assignment");
        }
        audit.record(AuditEvent.of("ROLE_REVOKED").record("ACCOUNT", a.accountId())
                .change("{\"role\":\"" + a.roleCode() + "\"}", null).build());
        forget();
    }

    @Override
    @Transactional
    public void suspend(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        requireOpen(accountId);
        db.sql("UPDATE auth.auth_account SET status = 'SUSPENDED' WHERE account_id = ?").param(accountId).update();
        db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                .params(Timestamp.from(clock.instant()), accountId).update();
        audit.record(AuditEvent.of("ACCOUNT_SUSPENDED").record("ACCOUNT", accountId).reason(reason).build());
        forget();
    }

    @Transactional
    public void unsuspend(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        requireOpen(accountId);
        db.sql("UPDATE auth.auth_account SET status = 'ACTIVE' WHERE account_id = ?").param(accountId).update();
        audit.record(AuditEvent.of("ACCOUNT_UNSUSPENDED").record("ACCOUNT", accountId).reason(reason).build());
        forget();
    }

    /** For good: the record and its history stay, and nothing opens it again (FR-UR-100, FR-UR-104). */
    @Transactional
    public void close(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        if (accountId.equals(by)) throw new ApiException("SELF_ACTION", 422, "Nobody closes their own account");
        requireOpen(accountId);
        db.sql("UPDATE auth.auth_account SET status = 'CLOSED' WHERE account_id = ?").param(accountId).update();
        db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                .params(Timestamp.from(clock.instant()), accountId).update();
        audit.record(AuditEvent.of("ACCOUNT_CLOSED").record("ACCOUNT", accountId).reason(reason).build());
        forget();
    }

    @Transactional
    public void closePinAccount(UUID accountId, String reason) {
        requirePinAccount(accountId);
        close(accountId, reason, null);
    }

    /** A keeper's access stops at this time; no time means it has no end (FR-UR-54). */
    @Transactional
    public void setEndDate(UUID accountId, Instant validUntil) {
        requirePinAccount(accountId);
        db.sql("UPDATE auth.auth_account SET valid_until = ? WHERE account_id = ?")
                .params(Arrays.asList(validUntil == null ? null : Timestamp.from(validUntil), accountId)).update();
        audit.record(AuditEvent.of("ACCOUNT_END_DATE_SET").record("ACCOUNT", accountId).build());
        forget();
    }

    /** The registry gives an owner or keeper their role. Safe to repeat. */
    @Transactional
    public UUID grantRegistryRole(UUID accountId, String roleCode, Scope scope) {
        requirePinAccount(accountId);
        Optional<UUID> held = db.sql("""
                SELECT assignment_id FROM auth.role_assignment WHERE account_id = ? AND role_code = ?
                  AND scope_level = ? AND scope_code = ? AND revoked_at IS NULL AND valid_to IS NULL""")
                .params(accountId, roleCode, scope.level().name(), scope.code()).query(UUID.class).optional();
        if (held.isPresent()) return held.get();
        return grantRole(accountId, roleCode, scope, null, false, null);
    }

    /** Locks the account until the transaction ends and returns its kind. A closed one cannot change. */
    String requireOpen(UUID accountId) {
        record Row(String kind, String status) {}
        Row row = db.sql("SELECT kind, status FROM auth.auth_account WHERE account_id = ? FOR UPDATE")
                .param(accountId).query((rs, i) -> new Row(rs.getString(1), rs.getString(2))).optional()
                .orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such account"));
        if ("CLOSED".equals(row.status())) throw new ApiException("ACCOUNT_CLOSED", 422, "This account is closed");
        return row.kind();
    }

    private void requirePinAccount(UUID accountId) {
        if (AccountKind.STAFF.name().equals(requireOpen(accountId))) {
            throw new ApiException("NOT_ALLOWED", 422, "This is for owner and keeper accounts only");
        }
    }

    boolean phoneTaken(String phone, UUID except) {
        return db.sql("""
                SELECT (SELECT count(*) FROM auth.auth_account WHERE phone = ? AND account_id <> ?)
                     + (SELECT count(*) FROM auth.staff_profile WHERE phone = ? AND account_id <> ?)""")
                .params(phone, except, phone, except).query(Long.class).single() > 0;
    }

    /** For a change already committed outside a Spring transaction annotation. */
    void forgetNow() {
        cache.clear();
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        if (reason.length() > MAX_REASON) {
            throw new ApiException("BAD_VALUE", 422, "Keep the reason within " + MAX_REASON + " characters");
        }
    }

    /** Region codes are 2 digits and district codes 4. The other code lists are not agreed yet. */
    public static void requireArea(Scope scope) {
        String form;
        if (scope.level() == ScopeLevel.NATIONAL) form = "ALL";
        else if (scope.level() == ScopeLevel.STATE) form = "[A-Z]{2,5}";
        else if (scope.level() == ScopeLevel.REGION) form = "\\d{2}";
        else if (scope.level() == ScopeLevel.DISTRICT) form = "\\d{4}";
        else form = "[A-Za-z0-9-]{1,40}";
        if (!scope.code().matches(form)) throw new ApiException("BAD_VALUE", 422, "Unknown area code");
    }

    /** This copy of the app forgets at once; another copy catches up within 60 seconds. */
    private void forget() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache.clear();
            }
        });
    }

    public List<Scope> scopesOf(UUID accountId) {
        db.sql("SELECT account_id FROM auth.auth_account WHERE account_id = ?").param(accountId)
                .query(UUID.class).optional()
                .orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such account"));
        return db.sql("""
                SELECT scope_level, scope_code FROM auth.role_assignment
                WHERE account_id = ? AND revoked_at IS NULL""").param(accountId)
                .query((rs, i) -> new Scope(ScopeLevel.valueOf(rs.getString(1)), rs.getString(2)))
                .list();
    }

    /** As below, but an owner's token also stops working once its session has been ended. */
    @Override
    public Access accessOf(String issuer, String subject, String sessionId) {
        if (sessionId != null && Tokens.ISSUER.equals(issuer) && db.sql("""
                SELECT count(*) FROM auth.refresh_token WHERE session_id = ?::uuid AND revoked_at IS NULL""")
                .param(sessionId).query(Long.class).single() == 0) {
            return Access.NONE;
        }
        return accessOf(issuer, subject);
    }

    @Override
    public Access accessOf(String issuer, String subject) {
        Instant now = clock.instant();
        String key = issuer + "|" + subject;
        Cached c = cache.get(key);
        if (c == null || now.isBefore(c.loaded()) || !now.isBefore(c.loaded().plus(CACHE))) {
            c = load(issuer, subject, now);
            // Unknown accounts are not cached: a new one must work at once.
            if (c.accountId() != null) cache.put(key, c);
        }
        // End dates are checked on every call, not only when loaded.
        boolean active = c.active() && (c.validUntil() == null || now.isBefore(c.validUntil()));
        List<Grant> current = new ArrayList<>();
        for (Dated dated : c.grants()) {
            if (dated.validTo() == null || now.isBefore(dated.validTo())) current.add(dated.grant());
        }
        return new Access(c.accountId(), active, current);
    }

    private Cached load(String issuer, String subject, Instant now) {
        boolean own = Tokens.ISSUER.equals(issuer);
        String sql = "SELECT account_id, status, valid_until FROM auth.auth_account WHERE "
                // Our own tokens come from phone and PIN, so they never speak for a staff account (no MFA).
                + (own ? "account_id = ?::uuid AND kind <> 'STAFF'" : "external_issuer = ? AND external_subject = ?");
        record Row(UUID id, String status, Timestamp until) {}
        Row f = db.sql(sql).params(own ? new Object[] {subject} : new Object[] {issuer, subject})
                .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3)))
                .optional().orElse(null);
        if (f == null) return new Cached(null, false, null, List.of(), now);
        List<Dated> grants = db.sql("""
                SELECT role_code, scope_level, scope_code, valid_to FROM auth.role_assignment
                WHERE account_id = ? AND revoked_at IS NULL AND valid_from <= ?""")
                .params(f.id(), Timestamp.from(now))
                .query((rs, i) -> new Dated(new Grant(rs.getString(1),
                        new Scope(ScopeLevel.valueOf(rs.getString(2)), rs.getString(3))),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
                .list();
        return new Cached(f.id(), "ACTIVE".equals(f.status()),
                f.until() == null ? null : f.until().toInstant(), grants, now);
    }
}
