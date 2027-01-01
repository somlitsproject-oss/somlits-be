package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditEvent.Outcome;
import so.molfr.somlits.auth.domain.PinRules;
import so.molfr.somlits.auth.infra.Secrets;
import so.molfr.somlits.auth.infra.Tokens;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

/** SMS codes, PIN and sessions. Counters are committed before anything can fail. */
@Service
public class SignIn {
    private static final Logger log = LoggerFactory.getLogger(SignIn.class);
    /** A renewal repeated this soon is taken as a lost reply, not a copied token. */
    private static final Duration RETRY_GRACE = Duration.ofSeconds(30);

    public record Session(String accessToken, long expiresIn, String refreshToken) {}

    private record Account(UUID id, String pinHash, String status) {}

    private final JdbcClient db;
    private final Clock clock;
    private final SettingsClient settings;
    private final Secrets secrets;
    private final Tokens tokens;
    private final AuditClient audit;
    private final ObjectProvider<SmsSender> sms;
    private final TransactionTemplate tx;
    private final int maxCodesPerHour;
    private final Accounts accounts;

    SignIn(JdbcClient db, Clock clock, SettingsClient settings, Secrets secrets, Tokens tokens, AuditClient audit,
           ObjectProvider<SmsSender> sms, TransactionTemplate tx,
           @Value("${somlits.auth.max-codes-per-hour:5000}") int maxCodesPerHour, Accounts accounts) {
        this.db = db;
        this.clock = clock;
        this.settings = settings;
        this.secrets = secrets;
        this.tokens = tokens;
        this.audit = audit;
        this.sms = sms;
        this.tx = tx;
        this.maxCodesPerHour = maxCodesPerHour;
        this.accounts = accounts;
    }

    public static String phone(String phone) {
        if (phone == null || !phone.matches("\\+\\d{8,15}")) {
            throw new ApiException("BAD_VALUE", 422, "Give the phone number as +252...");
        }
        return phone;
    }

    public void requestCode(String rawPhone) {
        String phone = phone(rawPhone);
        SmsSender sender = sms.getIfAvailable();
        if (sender == null) throw new ApiException("SMS_UNAVAILABLE", 503, "No SMS sender is configured");
        String code = secrets.digits(settings.get(Key.OTP_LENGTH));
        UUID challenge = UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            // Parallel requests for one phone queue here, so the hourly limit cannot be overrun.
            db.sql("SELECT pg_advisory_xact_lock(hashtext(?))").param(phone).query((rs, i) -> 0).single();
            Instant now = clock.instant();
            long sent = db.sql("SELECT count(*) FROM auth.otp_challenge WHERE phone = ? AND created_at > ?")
                    .params(phone, Timestamp.from(now.minus(Duration.ofHours(1)))).query(Long.class).single();
            if (sent >= settings.get(Key.OTP_MAX_SENDS)) {
                throw new ApiException("TOO_MANY_CODES", 429, "Too many codes; try later", 3600L);
            }
            // Caps the SMS bill when many numbers are tried; per-address limits belong at the gateway.
            long all = db.sql("SELECT count(*) FROM auth.otp_challenge WHERE created_at > ?")
                    .param(Timestamp.from(now.minus(Duration.ofHours(1)))).query(Long.class).single();
            if (all >= maxCodesPerHour) {
                log.warn("SECURITY: the hourly limit on SMS codes is reached");
                throw new ApiException("TOO_MANY_CODES", 429, "Too many codes; try later", 3600L);
            }
            db.sql("""
                    INSERT INTO auth.otp_challenge (challenge_id, phone, code_hash, attempts, expires_at, created_at)
                    VALUES (?, ?, ?, 0, ?, ?)""")
                    .params(challenge, phone, secrets.keyed(code),
                            Timestamp.from(now.plus(settings.get(Key.OTP_TTL))), Timestamp.from(now))
                    .update();
        });
        // Outside the transaction, so a slow SMS gateway holds no database connection.
        try {
            sender.sendCode(phone, code);
        } catch (RuntimeException e) {
            // Put it back in time: it neither counts against the hour nor replaces the code already held.
            Instant earlier = clock.instant().minus(Duration.ofHours(2));
            db.sql("UPDATE auth.otp_challenge SET created_at = ?, expires_at = ? WHERE challenge_id = ?")
                    .params(Timestamp.from(earlier), Timestamp.from(earlier), challenge).update();
            log.error("SMS could not be sent: {}", e.getClass().getSimpleName());
            throw new ApiException("SMS_UNAVAILABLE", 503, "The code could not be sent; try again");
        }
    }

    /** Returns a short-lived, single-use ticket for setting the PIN. */
    public String verifyCode(String rawPhone, String code) {
        String phone = phone(rawPhone);
        Timestamp now = Timestamp.from(clock.instant());
        record Challenge(UUID id, String hash) {}
        Challenge c = db.sql("""
                UPDATE auth.otp_challenge SET attempts = attempts + 1
                WHERE challenge_id = (SELECT challenge_id FROM auth.otp_challenge WHERE phone = ?
                                      ORDER BY created_at DESC LIMIT 1)
                  AND used_at IS NULL AND expires_at > ? AND attempts < ?
                RETURNING challenge_id, code_hash""")
                .params(phone, now, settings.get(Key.OTP_MAX_ATTEMPTS))
                .query((rs, i) -> new Challenge(rs.getObject(1, UUID.class), rs.getString(2)))
                .optional().orElseThrow(() -> badCode());
        if (code == null || !Secrets.same(c.hash(), secrets.keyed(code))) throw badCode();
        String ticket = secrets.token();
        int used = db.sql("""
                UPDATE auth.otp_challenge SET used_at = ?, ticket_hash = ?, ticket_expires = ?
                WHERE challenge_id = ? AND used_at IS NULL""")
                .params(now, secrets.keyed(ticket),
                        Timestamp.from(clock.instant().plus(settings.get(Key.OTP_TTL))), c.id())
                .update();
        if (used == 0) throw badCode();
        return ticket;
    }

    private static ApiException badCode() {
        return new ApiException("OTP_INVALID", 422, "Wrong, expired or used code");
    }

    public void setPin(String ticket, String pin) {
        if (!PinRules.strong(pin)) {
            throw new ApiException("WEAK_PIN", 422, "Use 4 to 6 digits, not all the same and not a straight run");
        }
        if (ticket == null) throw badCode();
        String hash = secrets.hashPin(pin);
        tx.executeWithoutResult(status -> {
            Timestamp now = Timestamp.from(clock.instant());
            String phone = db.sql("""
                    UPDATE auth.otp_challenge SET ticket_hash = NULL
                    WHERE ticket_hash = ? AND ticket_expires > ? RETURNING phone""")
                    .params(secrets.keyed(ticket), now).query(String.class).optional().orElseThrow(() -> badCode());
            UUID account = db.sql("UPDATE auth.auth_account SET pin_hash = ? WHERE phone = ? RETURNING account_id")
                    .params(hash, phone).query(UUID.class).optional().orElseThrow(() -> badCredentials());
            db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                    .params(now, account).update();
            db.sql("""
                    UPDATE auth.login_attempt SET failed_count = 0, locked_until = NULL, lock_count = 0,
                    lock_count_since = NULL WHERE phone = ?""").param(phone).update();
            audit.record(AuditEvent.of("PIN_SET").actor(account, null).record("ACCOUNT", account).build());
        });
    }

    public Session login(String rawPhone, String pin) {
        Account account = checkPin(phone(rawPhone), pin);
        return tx.execute(status -> {
            // Read again under a lock: a suspension may have arrived since the PIN was checked.
            String state = lockAccount(account.id());
            if (!"ACTIVE".equals(state)) denied(account);
            requireActive(state);
            audit.record(AuditEvent.of("SIGN_IN").actor(account.id(), null).record("ACCOUNT", account.id()).build());
            return open(account.id(), UUID.randomUUID(), clock.instant());
        });
    }

    /** The signed-in owner or keeper proves the PIN, then the new number by SMS code (FR-UR-66). */
    public void changePhone(UUID accountId, String newPhone, String code, String pin) {
        checkPin(pinAccountPhone(accountId), pin);
        movePhone(accountId, newPhone, code);
    }

    /** For a field officer who has checked the person's identity at the office (FR-UR-73). */
    public void changePhoneAfterIdentityCheck(UUID accountId, String newPhone, String code) {
        pinAccountPhone(accountId);
        movePhone(accountId, newPhone, code);
    }

    private String pinAccountPhone(UUID accountId) {
        return db.sql("""
                SELECT phone FROM auth.auth_account
                WHERE account_id = ? AND kind <> 'STAFF' AND status = 'ACTIVE'""")
                .param(accountId).query(String.class).optional()
                .orElseThrow(() -> new ApiException("NOT_ALLOWED", 422, "This account has no phone to change"));
    }

    private void movePhone(UUID accountId, String rawPhone, String code) {
        String phone = phone(rawPhone);
        verifyCode(phone, code);
        tx.executeWithoutResult(status -> {
            accounts.lockPhone(phone);
            if (accounts.phoneTaken(phone, accountId)) {
                throw new ApiException("PHONE_IN_USE", 422, "This phone already has an account");
            }
            requireActive(lockAccount(accountId));
            Timestamp now = Timestamp.from(clock.instant());
            db.sql("""
                    INSERT INTO auth.account_history (account_id, phone, changed_by, changed_at)
                    SELECT account_id, phone, ?, ? FROM auth.auth_account WHERE account_id = ?""")
                    .params(accountId, now, accountId).update();
            db.sql("UPDATE auth.auth_account SET phone = ? WHERE account_id = ?").params(phone, accountId).update();
            db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                    .params(now, accountId).update();
            db.sql("DELETE FROM auth.login_attempt WHERE phone = ?").param(phone).update();
            audit.record(AuditEvent.of("PHONE_CHANGED").record("ACCOUNT", accountId).build());
        });
        accounts.forgetNow();
    }

    /** Counts the try, applies the locks and returns the account only if the PIN is right. */
    private Account checkPin(String phone, String pin) {
        int max = settings.get(Key.PIN_MAX_ATTEMPTS);
        Instant now = clock.instant();
        record Attempt(int count, Timestamp lockedUntil, int locks) {}
        // Count first, in its own commit: a rollback or parallel guesses cannot skip the lock.
        Attempt attempt = db.sql("""
                INSERT INTO auth.login_attempt AS a (phone, failed_count, updated_at) VALUES (:phone, 1, :now)
                ON CONFLICT (phone) DO UPDATE SET
                  updated_at = :now,
                  failed_count = CASE WHEN a.locked_until <= :now THEN 1 ELSE a.failed_count + 1 END,
                  locked_until = CASE WHEN a.locked_until <= :now THEN NULL
                                      WHEN a.failed_count + 1 >= :max THEN coalesce(a.locked_until, :until)
                                      ELSE a.locked_until END
                RETURNING failed_count, locked_until, lock_count""")
                .param("phone", phone).param("now", Timestamp.from(now)).param("max", max)
                .param("until", Timestamp.from(now.plus(settings.get(Key.PIN_LOCK))))
                .query((rs, i) -> new Attempt(rs.getInt(1), rs.getTimestamp(2), rs.getInt(3)))
                .single();
        Account account = db.sql("SELECT account_id, pin_hash, status FROM auth.auth_account WHERE phone = ?")
                .param(phone)
                .query((rs, i) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .optional().orElse(null);
        if (attempt.locks() >= settings.get(Key.PIN_LOCKS_BEFORE_RESET)) {
            denied(account);
            throw new ApiException("PIN_RESET_REQUIRED", 429, "Too many wrong tries; set a new PIN by SMS code");
        }
        if (attempt.count() > max) {
            denied(account);
            long wait = attempt.lockedUntil() == null ? 60
                    : Math.max(1, Duration.between(now, attempt.lockedUntil().toInstant()).toSeconds());
            throw new ApiException("LOCKED", 429, "Too many wrong tries", wait);
        }
        boolean right = secrets.pinMatches(pin == null ? "" : pin, account == null ? null : account.pinHash());
        if (!right) {
            AuditEvent.Builder failed = AuditEvent.of("SIGN_IN").outcome(Outcome.FAILED);
            if (account != null) failed.record("ACCOUNT", account.id());
            audit.recordAlways(failed.build());
            if (attempt.count() == max) countLock(phone, account, now);
            throw badCredentials();
        }
        db.sql("UPDATE auth.login_attempt SET failed_count = 0, locked_until = NULL WHERE phone = ?")
                .param(phone).update();
        return account;
    }

    public Session refresh(String token) {
        String hash = secrets.keyed(token == null ? "" : token);
        Timestamp now = Timestamp.from(clock.instant());
        record Used(UUID account, UUID session, Timestamp started) {}
        // One transaction with the account locked, so no logout or suspension can slip in before the new token.
        Session next = tx.execute(status -> {
            UUID account = db.sql("SELECT account_id FROM auth.refresh_token WHERE token_hash = ?")
                    .param(hash).query(UUID.class).optional().orElse(null);
            if (account == null) return null;
            String state = lockAccount(account);
            Used used = db.sql("""
                    UPDATE auth.refresh_token SET used_at = ?
                    WHERE token_hash = ? AND used_at IS NULL AND revoked_at IS NULL AND expires_at > ?
                    RETURNING account_id, session_id, session_started_at""")
                    .params(now, hash, now)
                    .query((rs, i) -> new Used(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getTimestamp(3)))
                    .optional().orElse(null);
            if (used == null) {
                // The same token again within seconds, its successor never used: the reply was lost.
                used = db.sql("""
                        SELECT account_id, session_id, session_started_at FROM auth.refresh_token r
                        WHERE token_hash = ? AND revoked_at IS NULL AND expires_at > ? AND used_at > ?
                          AND NOT EXISTS (SELECT 1 FROM auth.refresh_token n
                                          WHERE n.session_id = r.session_id AND n.used_at > r.used_at
                                            AND n.revoked_at IS NULL)""")
                        .params(hash, now, Timestamp.from(now.toInstant().minus(RETRY_GRACE)))
                        .query((rs, i) -> new Used(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                                rs.getTimestamp(3)))
                        .optional().orElse(null);
                if (used != null) {
                    // Marked used too: if the replaced token ever turns up, the session ends.
                    db.sql("""
                            UPDATE auth.refresh_token SET used_at = ?, revoked_at = ?
                            WHERE session_id = ? AND used_at IS NULL AND revoked_at IS NULL""")
                            .params(now, now, used.session()).update();
                }
            }
            if (used == null) {
                // A token used twice means it was copied: end the whole session.
                int ended = db.sql("""
                        UPDATE auth.refresh_token SET revoked_at = ? WHERE revoked_at IS NULL AND session_id =
                        (SELECT session_id FROM auth.refresh_token WHERE token_hash = ? AND used_at IS NOT NULL)""")
                        .params(now, hash).update();
                if (ended > 0) {
                    log.warn("SECURITY: a used sign-in token came back for account {}", account);
                    audit.record(AuditEvent.of("TOKEN_REUSED").outcome(Outcome.DENIED)
                            .record("ACCOUNT", account).build());
                }
                return null;
            }
            requireActive(state);
            return open(used.account(), used.session(),
                    used.started() == null ? now.toInstant() : used.started().toInstant());
        });
        if (next == null) throw badCredentials();
        return next;
    }

    public void logout(UUID accountId, UUID sessionId) {
        tx.executeWithoutResult(status -> {
            lockAccount(accountId);
            db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE session_id = ? AND revoked_at IS NULL")
                    .params(Timestamp.from(clock.instant()), sessionId).update();
            audit.record(AuditEvent.of("LOGOUT").record("ACCOUNT", accountId).build());
        });
    }

    private void countLock(String phone, Account account, Instant now) {
        Timestamp dayAgo = Timestamp.from(now.minus(Duration.ofDays(1)));
        int locks = db.sql("""
                UPDATE auth.login_attempt SET
                  lock_count = CASE WHEN lock_count_since > :dayAgo THEN lock_count + 1 ELSE 1 END,
                  lock_count_since = CASE WHEN lock_count_since > :dayAgo THEN lock_count_since ELSE :now END
                WHERE phone = :phone RETURNING lock_count""")
                .param("phone", phone).param("now", Timestamp.from(now)).param("dayAgo", dayAgo)
                .query(Integer.class).single();
        if (locks >= settings.get(Key.PIN_LOCKS_BEFORE_RESET)) {
            log.warn("SECURITY: PIN blocked for account {}", account == null ? "unknown" : account.id());
        }
    }

    private void denied(Account account) {
        AuditEvent.Builder event = AuditEvent.of("SIGN_IN").outcome(Outcome.DENIED);
        if (account != null) event.record("ACCOUNT", account.id());
        audit.recordAlways(event.build());
    }

    /** Held until the transaction ends. Returns the account's status as it is now. */
    private String lockAccount(UUID account) {
        return db.sql("""
                SELECT CASE WHEN status = 'ACTIVE' AND valid_until <= ? THEN 'ENDED' ELSE status END
                FROM auth.auth_account WHERE account_id = ? FOR NO KEY UPDATE""")
                .params(Timestamp.from(clock.instant()), account).query(String.class).single();
    }

    private Session open(UUID account, UUID session, Instant started) {
        String refresh = secrets.token();
        Instant expires = clock.instant().plus(settings.get(Key.REFRESH_TTL));
        Instant end = started.plus(settings.get(Key.SESSION_MAX));
        db.sql("""
                INSERT INTO auth.refresh_token (token_hash, account_id, session_id, expires_at, session_started_at)
                VALUES (?, ?, ?, ?, ?)""")
                .params(secrets.keyed(refresh), account, session,
                        Timestamp.from(expires.isBefore(end) ? expires : end), Timestamp.from(started))
                .update();
        Duration life = settings.get(Key.ACCESS_TTL);
        return new Session(tokens.access(account, session, life), life.toSeconds(), refresh);
    }

    private static ApiException badCredentials() {
        return new ApiException("INVALID_CREDENTIALS", 401, "Sign-in failed");
    }

    private static void requireActive(String status) {
        if (!"ACTIVE".equals(status)) {
            throw new ApiException("ACCOUNT_SUSPENDED", 403, "This account is not active");
        }
    }
}
