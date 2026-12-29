package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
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

    SignIn(JdbcClient db, Clock clock, SettingsClient settings, Secrets secrets, Tokens tokens, AuditClient audit,
           ObjectProvider<SmsSender> sms, TransactionTemplate tx) {
        this.db = db;
        this.clock = clock;
        this.settings = settings;
        this.secrets = secrets;
        this.tokens = tokens;
        this.audit = audit;
        this.sms = sms;
        this.tx = tx;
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
        tx.executeWithoutResult(status -> {
            // Parallel requests for one phone queue here, so the hourly limit cannot be overrun.
            db.sql("SELECT pg_advisory_xact_lock(hashtext(?))").param(phone).query((rs, i) -> 0).single();
            Instant now = clock.instant();
            long sent = db.sql("SELECT count(*) FROM auth.otp_challenge WHERE phone = ? AND created_at > ?")
                    .params(phone, Timestamp.from(now.minus(Duration.ofHours(1)))).query(Long.class).single();
            if (sent >= settings.get(Key.OTP_MAX_SENDS)) {
                throw new ApiException("TOO_MANY_CODES", 429, "Too many codes; try later", 3600L);
            }
            String code = secrets.digits(settings.get(Key.OTP_LENGTH));
            db.sql("""
                    INSERT INTO auth.otp_challenge (challenge_id, phone, code_hash, attempts, expires_at, created_at)
                    VALUES (?, ?, ?, 0, ?, ?)""")
                    .params(UUID.randomUUID(), phone, secrets.keyed(code),
                            Timestamp.from(now.plus(settings.get(Key.OTP_TTL))), Timestamp.from(now))
                    .update();
            sender.sendCode(phone, code);
        });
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
                .optional().orElseThrow(SignIn::badCode);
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
                    .params(secrets.keyed(ticket), now).query(String.class).optional().orElseThrow(SignIn::badCode);
            UUID account = db.sql("UPDATE auth.auth_account SET pin_hash = ? WHERE phone = ? RETURNING account_id")
                    .params(hash, phone).query(UUID.class).optional().orElseThrow(SignIn::badCredentials);
            db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL")
                    .params(now, account).update();
            audit.record(AuditEvent.of("PIN_SET").actor(account, null).record("ACCOUNT", account).build());
        });
    }

    public Session login(String rawPhone, String pin) {
        String phone = phone(rawPhone);
        int max = settings.get(Key.PIN_MAX_ATTEMPTS);
        Instant now = clock.instant();
        record Attempt(int count, Timestamp lockedUntil) {}
        // Count first, in its own commit: a rollback or parallel guesses cannot skip the lock.
        Attempt attempt = db.sql("""
                INSERT INTO auth.login_attempt AS a (phone, failed_count) VALUES (:phone, 1)
                ON CONFLICT (phone) DO UPDATE SET
                  failed_count = CASE WHEN a.locked_until <= :now THEN 1 ELSE a.failed_count + 1 END,
                  locked_until = CASE WHEN a.locked_until <= :now THEN NULL
                                      WHEN a.failed_count + 1 >= :max THEN coalesce(a.locked_until, :until)
                                      ELSE a.locked_until END
                RETURNING failed_count, locked_until""")
                .param("phone", phone).param("now", Timestamp.from(now)).param("max", max)
                .param("until", Timestamp.from(now.plus(settings.get(Key.PIN_LOCK))))
                .query((rs, i) -> new Attempt(rs.getInt(1), rs.getTimestamp(2)))
                .single();
        if (attempt.count() > max) {
            audit.recordAlways(AuditEvent.of("SIGN_IN").outcome(Outcome.DENIED).build());
            long wait = attempt.lockedUntil() == null ? 60
                    : Math.max(1, Duration.between(now, attempt.lockedUntil().toInstant()).toSeconds());
            throw new ApiException("LOCKED", 429, "Too many wrong tries", wait);
        }
        Account account = db.sql("SELECT account_id, pin_hash, status FROM auth.auth_account WHERE phone = ?")
                .param(phone)
                .query((rs, i) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .optional().orElse(null);
        boolean right = secrets.pinMatches(pin == null ? "" : pin, account == null ? null : account.pinHash());
        if (!right) {
            var failed = AuditEvent.of("SIGN_IN").outcome(Outcome.FAILED);
            if (account != null) failed.record("ACCOUNT", account.id());
            audit.recordAlways(failed.build());
            throw badCredentials();
        }
        db.sql("UPDATE auth.login_attempt SET failed_count = 0, locked_until = NULL WHERE phone = ?")
                .param(phone).update();
        requireActive(account.status());
        return tx.execute(status -> {
            audit.record(AuditEvent.of("SIGN_IN").actor(account.id(), null).record("ACCOUNT", account.id()).build());
            return open(account.id(), UUID.randomUUID());
        });
    }

    public Session refresh(String token) {
        String hash = secrets.keyed(token == null ? "" : token);
        Timestamp now = Timestamp.from(clock.instant());
        record Used(UUID account, UUID session) {}
        Used used = tx.execute(status -> db.sql("""
                UPDATE auth.refresh_token SET used_at = ?
                WHERE token_hash = ? AND used_at IS NULL AND revoked_at IS NULL AND expires_at > ?
                RETURNING account_id, session_id""")
                .params(now, hash, now)
                .query((rs, i) -> new Used(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .optional().orElse(null));
        if (used == null) {
            // A token used twice means it was copied: end the whole session.
            db.sql("""
                    UPDATE auth.refresh_token SET revoked_at = ? WHERE revoked_at IS NULL AND session_id =
                    (SELECT session_id FROM auth.refresh_token WHERE token_hash = ? AND used_at IS NOT NULL)""")
                    .params(now, hash).update();
            throw badCredentials();
        }
        requireActive(db.sql("SELECT status FROM auth.auth_account WHERE account_id = ?")
                .param(used.account()).query(String.class).single());
        return open(used.account(), used.session());
    }

    public void logout(UUID accountId, UUID sessionId) {
        tx.executeWithoutResult(status -> {
            db.sql("UPDATE auth.refresh_token SET revoked_at = ? WHERE session_id = ? AND revoked_at IS NULL")
                    .params(Timestamp.from(clock.instant()), sessionId).update();
            audit.record(AuditEvent.of("LOGOUT").record("ACCOUNT", accountId).build());
        });
    }

    private Session open(UUID account, UUID session) {
        String refresh = secrets.token();
        db.sql("INSERT INTO auth.refresh_token (token_hash, account_id, session_id, expires_at) VALUES (?, ?, ?, ?)")
                .params(secrets.keyed(refresh), account, session,
                        Timestamp.from(clock.instant().plus(settings.get(Key.REFRESH_TTL))))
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
