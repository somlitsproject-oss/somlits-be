package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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

    public record Assignment(UUID assignmentId, UUID accountId, String roleCode, Scope scope) {}

    private record Dated(Grant grant, Instant validTo) {}
    private record Cached(UUID accountId, boolean active, List<Dated> grants, Instant loaded) {}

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
        try {
            db.sql("""
                    INSERT INTO auth.auth_account (account_id, kind, phone, person_ref, status, created_at)
                    VALUES (?, ?, ?, ?, 'ACTIVE', ?)""")
                    .params(Arrays.asList(id, kind.name(), SignIn.phone(phone), personRef, Timestamp.from(clock.instant())))
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ApiException("ACCOUNT_EXISTS", 422, "This phone already has an account");
        }
        audit.record(AuditEvent.of("ACCOUNT_CREATED").record("ACCOUNT", id).build());
        return id;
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
        if (roleCode == null || !roleCode.matches("R\\d{2}|DPO")) {
            throw new ApiException("BAD_VALUE", 422, "Unknown role code");
        }
        if (accountId.equals(grantedBy)) throw new ApiException("SELF_GRANT", 422, "Nobody gives a role to themselves");
        // Two parallel grants to one account queue here, so they cannot both pass the pair check.
        db.sql("SELECT account_id FROM auth.auth_account WHERE account_id = ? FOR UPDATE").param(accountId)
                .query(UUID.class).optional()
                .orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such account"));
        for (String held : activeRoles(accountId)) {
            if (forbiddenPairs.contains(held + ":" + roleCode) || forbiddenPairs.contains(roleCode + ":" + held)) {
                throw new ApiException("ROLE_CONFLICT", 422, held + " and " + roleCode + " break separation of duties");
            }
        }
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        db.sql("""
                INSERT INTO auth.role_assignment
                (assignment_id, account_id, role_code, scope_level, scope_code, valid_from, valid_to, granted_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(Arrays.asList(id, accountId, roleCode, scope.level().name(), scope.code(), Timestamp.from(now),
                        validTo == null ? null : Timestamp.from(validTo), grantedBy))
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
        db.sql("UPDATE auth.role_assignment SET revoked_at = ?, revoked_by = ? WHERE assignment_id = ?")
                .params(Arrays.asList(Timestamp.from(clock.instant()), revokedBy, assignmentId)).update();
        audit.record(AuditEvent.of("ROLE_REVOKED").record("ACCOUNT", a.accountId())
                .change("{\"role\":\"" + a.roleCode() + "\"}", null).build());
        forget();
    }

    @Override
    @Transactional
    public void suspend(UUID accountId, String reason, UUID by) {
        if (reason == null || reason.isBlank()) throw new ApiException("REASON_REQUIRED", 422, "Give a reason");
        if (db.sql("UPDATE auth.auth_account SET status = 'SUSPENDED' WHERE account_id = ?")
                .param(accountId).update() == 0) {
            throw new ApiException("NOT_FOUND", 404, "No such account");
        }
        db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                .params(Timestamp.from(clock.instant()), accountId).update();
        audit.record(AuditEvent.of("ACCOUNT_SUSPENDED").record("ACCOUNT", accountId).reason(reason).build());
        forget();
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
        return load(Tokens.ISSUER, accountId.toString(), clock.instant()).grants().stream()
                .map(d -> d.grant().scope()).toList();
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
        return new Access(c.accountId(), c.active(), c.grants().stream()
                .filter(d -> d.validTo() == null || now.isBefore(d.validTo())).map(Dated::grant).toList());
    }

    private Cached load(String issuer, String subject, Instant now) {
        boolean own = Tokens.ISSUER.equals(issuer);
        var sql = "SELECT account_id, status FROM auth.auth_account WHERE "
                + (own ? "account_id = ?::uuid" : "external_issuer = ? AND external_subject = ?");
        record Found(UUID id, String status) {}
        Found f = db.sql(sql).params(own ? new Object[] {subject} : new Object[] {issuer, subject})
                .query((rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getString(2)))
                .optional().orElse(null);
        if (f == null) return new Cached(null, false, List.of(), now);
        List<Dated> grants = db.sql("""
                SELECT role_code, scope_level, scope_code, valid_to FROM auth.role_assignment
                WHERE account_id = ? AND revoked_at IS NULL AND valid_from <= ?""")
                .params(f.id(), Timestamp.from(now))
                .query((rs, i) -> new Dated(new Grant(rs.getString(1),
                        new Scope(ScopeLevel.valueOf(rs.getString(2)), rs.getString(3))),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
                .list();
        return new Cached(f.id(), "ACTIVE".equals(f.status()), grants, now);
    }
}
