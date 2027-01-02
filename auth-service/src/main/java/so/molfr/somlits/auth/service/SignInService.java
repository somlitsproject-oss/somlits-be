package so.molfr.somlits.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditEvent.Outcome;
import so.molfr.somlits.auth.client.SmsSender;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.LoginAttempt;
import so.molfr.somlits.auth.model.OtpChallenge;
import so.molfr.somlits.auth.model.PinAccount;
import so.molfr.somlits.auth.model.RefreshSession;
import so.molfr.somlits.auth.model.SessionResponse;
import so.molfr.somlits.auth.repository.AccountRepository;
import so.molfr.somlits.auth.repository.LoginAttemptRepository;
import so.molfr.somlits.auth.repository.OtpRepository;
import so.molfr.somlits.auth.repository.RefreshTokenRepository;
import so.molfr.somlits.auth.security.Secrets;
import so.molfr.somlits.auth.security.Tokens;
import so.molfr.somlits.auth.util.PinRules;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

/**
 * SMS codes, PIN and sessions. Counters are committed before anything can fail.
 *
 * <p>"tx.execute(...)" runs the code inside one database transaction: everything is saved together,
 * or nothing is saved when an exception is thrown.
 */
@Service
public class SignInService {
    private static final Logger log = LoggerFactory.getLogger(SignInService.class);
    /** A renewal repeated this soon is taken as a lost reply, not a copied token. */
    private static final Duration RETRY_GRACE = Duration.ofSeconds(30);

    private final AccountRepository accountRepository;
    private final OtpRepository otpRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;
    private final SettingsClient settings;
    private final Secrets secrets;
    private final Tokens tokens;
    private final AuditClient audit;
    private final ObjectProvider<SmsSender> sms;
    private final TransactionTemplate tx;
    private final int maxCodesPerHour;
    private final AccountService accountService;

    public SignInService(AccountRepository accountRepository, OtpRepository otpRepository,
                         LoginAttemptRepository loginAttemptRepository,
                         RefreshTokenRepository refreshTokenRepository, Clock clock, SettingsClient settings,
                         Secrets secrets, Tokens tokens, AuditClient audit, ObjectProvider<SmsSender> sms,
                         TransactionTemplate tx,
                         @Value("${somlits.auth.max-codes-per-hour:5000}") int maxCodesPerHour,
                         AccountService accountService) {
        this.accountRepository = accountRepository;
        this.otpRepository = otpRepository;
        this.loginAttemptRepository = loginAttemptRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
        this.settings = settings;
        this.secrets = secrets;
        this.tokens = tokens;
        this.audit = audit;
        this.sms = sms;
        this.tx = tx;
        this.maxCodesPerHour = maxCodesPerHour;
        this.accountService = accountService;
    }

    // ---------- SMS code ----------

    public void requestCode(String rawPhone) {
        String phone = InputRules.phone(rawPhone);
        SmsSender sender = sms.getIfAvailable();
        if (sender == null) {
            throw new AuthException("SMS_UNAVAILABLE", 503, "No SMS sender is configured");
        }
        String code = secrets.digits(settings.get(Key.OTP_LENGTH));
        UUID challenge = UUID.randomUUID();
        tx.executeWithoutResult(status -> saveCode(challenge, phone, code));

        // Outside the transaction, so a slow SMS gateway holds no database connection.
        try {
            sender.sendCode(phone, code);
        } catch (RuntimeException e) {
            // Put it back in time: it neither counts against the hour nor replaces the code already held.
            otpRepository.backdate(challenge, clock.instant().minus(Duration.ofHours(2)));
            log.error("SMS could not be sent: {}", e.getClass().getSimpleName());
            throw new AuthException("SMS_UNAVAILABLE", 503, "The code could not be sent; try again");
        }
    }

    private void saveCode(UUID challenge, String phone, String code) {
        otpRepository.lockPhone(phone);
        Instant now = clock.instant();
        Instant oneHourAgo = now.minus(Duration.ofHours(1));
        if (otpRepository.countForPhoneSince(phone, oneHourAgo) >= settings.get(Key.OTP_MAX_SENDS)) {
            throw tooManyCodes();
        }
        // Caps the SMS bill when many numbers are tried; per-address limits belong at the gateway.
        if (otpRepository.countAllSince(oneHourAgo) >= maxCodesPerHour) {
            log.warn("SECURITY: the hourly limit on SMS codes is reached");
            throw tooManyCodes();
        }
        Instant expires = now.plus(settings.get(Key.OTP_TTL));
        otpRepository.insert(challenge, phone, secrets.keyed(code), expires, now);
    }

    /** Returns a short-lived, single-use ticket for setting the PIN. */
    public String verifyCode(String rawPhone, String code) {
        String phone = InputRules.phone(rawPhone);
        Instant now = clock.instant();
        OtpChallenge challenge = otpRepository.countTry(phone, now, settings.get(Key.OTP_MAX_ATTEMPTS));
        if (challenge == null) {
            throw badCode();
        }
        if (code == null || !Secrets.same(challenge.getCodeHash(), secrets.keyed(code))) {
            throw badCode();
        }
        String ticket = secrets.token();
        Instant ticketExpires = clock.instant().plus(settings.get(Key.OTP_TTL));
        if (!otpRepository.markUsed(challenge.getId(), now, secrets.keyed(ticket), ticketExpires)) {
            throw badCode();
        }
        return ticket;
    }

    // ---------- PIN ----------

    public void setPin(String ticket, String pin) {
        if (!PinRules.isStrong(pin)) {
            throw new AuthException("WEAK_PIN", 422, "Use 4 to 6 digits, not all the same and not a straight run");
        }
        if (ticket == null) {
            throw badCode();
        }
        String pinHash = secrets.hashPin(pin);
        tx.executeWithoutResult(status -> saveNewPin(ticket, pinHash));
    }

    private void saveNewPin(String ticket, String pinHash) {
        Instant now = clock.instant();
        String phone = otpRepository.takeTicket(secrets.keyed(ticket), now);
        if (phone == null) {
            throw badCode();
        }
        UUID accountId = accountRepository.setPinHash(phone, pinHash);
        if (accountId == null) {
            throw badCredentials();
        }
        refreshTokenRepository.revokeAll(accountId, now);
        loginAttemptRepository.reset(phone);
        audit.record(AuditEvent.of("PIN_SET").actor(accountId, null).record("ACCOUNT", accountId).build());
    }

    public SessionResponse login(String rawPhone, String pin) {
        PinAccount account = checkPin(InputRules.phone(rawPhone), pin);
        return tx.execute(status -> startSession(account));
    }

    private SessionResponse startSession(PinAccount account) {
        // Read again under a lock: a suspension may have arrived since the PIN was checked.
        String status = lockAccount(account.getId());
        if (!"ACTIVE".equals(status)) {
            recordDenied(account);
        }
        requireActive(status);
        UUID accountId = account.getId();
        audit.record(AuditEvent.of("SIGN_IN").actor(accountId, null).record("ACCOUNT", accountId).build());
        return issueTokens(accountId, UUID.randomUUID(), clock.instant());
    }

    /** Counts the try, applies the locks and returns the account only if the PIN is right. */
    private PinAccount checkPin(String phone, String pin) {
        int max = settings.get(Key.PIN_MAX_ATTEMPTS);
        Instant now = clock.instant();
        // Count first, in its own commit: a rollback or parallel guesses cannot skip the lock.
        LoginAttempt attempt = loginAttemptRepository.countTry(phone, now, max,
                now.plus(settings.get(Key.PIN_LOCK)));
        PinAccount account = accountRepository.findByPhone(phone);

        if (attempt.getLocks() >= settings.get(Key.PIN_LOCKS_BEFORE_RESET)) {
            recordDenied(account);
            throw new AuthException("PIN_RESET_REQUIRED", 429, "Too many wrong tries; set a new PIN by SMS code");
        }
        if (attempt.getCount() > max) {
            recordDenied(account);
            long waitSeconds = 60;
            if (attempt.getLockedUntil() != null) {
                waitSeconds = Math.max(1, Duration.between(now, attempt.getLockedUntil()).toSeconds());
            }
            throw new AuthException("LOCKED", 429, "Too many wrong tries", waitSeconds);
        }

        String givenPin = pin == null ? "" : pin;
        String storedHash = account == null ? null : account.getPinHash();
        if (!secrets.pinMatches(givenPin, storedHash)) {
            recordFailed(account);
            if (attempt.getCount() == max) {
                countLock(phone, account, now);
            }
            throw badCredentials();
        }
        loginAttemptRepository.clearFailures(phone);
        return account;
    }

    private void countLock(String phone, PinAccount account, Instant now) {
        int locks = loginAttemptRepository.countLock(phone, now, now.minus(Duration.ofDays(1)));
        if (locks >= settings.get(Key.PIN_LOCKS_BEFORE_RESET)) {
            Object who = account == null ? "unknown" : account.getId();
            log.warn("SECURITY: PIN blocked for account {}", who);
        }
    }

    // ---------- changing the phone ----------

    /** The signed-in owner or keeper proves the PIN, then the new number by SMS code (FR-UR-66). */
    public void changePhone(UUID accountId, String newPhone, String code, String pin) {
        checkPin(pinAccountPhone(accountId), pin);
        movePhone(accountId, newPhone, code);
    }

    /** For a field officer who has checked the person's identity at the office (FR-UR-73). */
    public void changePhoneAfterIdentityCheck(UUID accountId, String newPhone, String code) {
        pinAccountPhone(accountId);   // refuses staff and inactive accounts
        movePhone(accountId, newPhone, code);
    }

    private String pinAccountPhone(UUID accountId) {
        String phone = accountRepository.findActivePinAccountPhone(accountId);
        if (phone == null) {
            throw new AuthException("NOT_ALLOWED", 422, "This account has no phone to change");
        }
        return phone;
    }

    private void movePhone(UUID accountId, String rawPhone, String code) {
        String phone = InputRules.phone(rawPhone);
        verifyCode(phone, code);
        tx.executeWithoutResult(status -> savePhone(accountId, phone));
        accountService.clearCache();
    }

    private void savePhone(UUID accountId, String phone) {
        accountRepository.lockPhone(phone);
        if (accountRepository.phoneTakenByOther(phone, accountId)) {
            throw new AuthException("PHONE_IN_USE", 422, "This phone already has an account");
        }
        requireActive(lockAccount(accountId));
        Instant now = clock.instant();
        accountRepository.keepOldPhone(accountId, now);
        accountRepository.setPhone(accountId, phone);
        refreshTokenRepository.revokeAll(accountId, now);
        loginAttemptRepository.delete(phone);
        audit.record(AuditEvent.of("PHONE_CHANGED").record("ACCOUNT", accountId).build());
    }

    // ---------- sessions ----------

    public SessionResponse refresh(String refreshToken) {
        String tokenHash = secrets.keyed(refreshToken == null ? "" : refreshToken);
        // One transaction with the account locked, so no logout or suspension can slip in before the new token.
        SessionResponse next = tx.execute(status -> renew(tokenHash));
        // Thrown here, after the transaction, so that ending a copied session is still saved.
        if (next == null) {
            throw badCredentials();
        }
        return next;
    }

    /** Returns null when the token must be refused. */
    private SessionResponse renew(String tokenHash) {
        Instant now = clock.instant();
        UUID accountId = refreshTokenRepository.findAccountId(tokenHash);
        if (accountId == null) {
            return null;
        }
        String status = lockAccount(accountId);

        RefreshSession session = refreshTokenRepository.use(tokenHash, now);
        if (session == null) {
            // The same token again within seconds, its successor never used: the reply was lost.
            session = refreshTokenRepository.findLostReply(tokenHash, now, now.minus(RETRY_GRACE));
            if (session != null) {
                refreshTokenRepository.replaceUnused(session.getSessionId(), now);
            }
        }
        if (session == null) {
            endCopiedSession(tokenHash, accountId, now);
            return null;
        }
        requireActive(status);
        Instant started = session.getStartedAt() == null ? now : session.getStartedAt();
        return issueTokens(session.getAccountId(), session.getSessionId(), started);
    }

    /** A token used twice means it was copied: end the whole session. */
    private void endCopiedSession(String tokenHash, UUID accountId, Instant now) {
        int ended = refreshTokenRepository.revokeSessionOfUsedToken(tokenHash, now);
        if (ended > 0) {
            log.warn("SECURITY: a used sign-in token came back for account {}", accountId);
            audit.record(AuditEvent.of("TOKEN_REUSED").outcome(Outcome.DENIED)
                    .record("ACCOUNT", accountId).build());
        }
    }

    public void logout(UUID accountId, UUID sessionId) {
        tx.executeWithoutResult(status -> endSession(accountId, sessionId));
    }

    private void endSession(UUID accountId, UUID sessionId) {
        lockAccount(accountId);
        refreshTokenRepository.revokeSession(sessionId, clock.instant());
        audit.record(AuditEvent.of("LOGOUT").record("ACCOUNT", accountId).build());
    }

    /** Creates a new access token and refresh token. */
    private SessionResponse issueTokens(UUID accountId, UUID sessionId, Instant started) {
        String refreshToken = secrets.token();
        Instant expires = clock.instant().plus(settings.get(Key.REFRESH_TTL));
        Instant sessionEnd = started.plus(settings.get(Key.SESSION_MAX));
        // A refresh token never outlives its session.
        if (sessionEnd.isBefore(expires)) {
            expires = sessionEnd;
        }
        refreshTokenRepository.insert(secrets.keyed(refreshToken), accountId, sessionId, expires, started);
        Duration life = settings.get(Key.ACCESS_TTL);
        String accessToken = tokens.access(accountId, sessionId, life);
        return new SessionResponse(accessToken, life.toSeconds(), refreshToken);
    }

    /** Locks the account until the transaction ends. Returns its status as it is now. */
    private String lockAccount(UUID accountId) {
        return accountRepository.lockStatus(accountId, clock.instant());
    }

    // ---------- audit and errors ----------

    // recordAlways keeps the entry even when the surrounding transaction is rolled back.
    private void recordDenied(PinAccount account) {
        recordSignInProblem(account, Outcome.DENIED);
    }

    private void recordFailed(PinAccount account) {
        recordSignInProblem(account, Outcome.FAILED);
    }

    private void recordSignInProblem(PinAccount account, Outcome outcome) {
        AuditEvent.Builder event = AuditEvent.of("SIGN_IN").outcome(outcome);
        if (account != null) {
            event.record("ACCOUNT", account.getId());
        }
        audit.recordAlways(event.build());
    }

    private static AuthException tooManyCodes() {
        return new AuthException("TOO_MANY_CODES", 429, "Too many codes; try later", 3600L);
    }

    private static AuthException badCode() {
        return new AuthException("OTP_INVALID", 422, "Wrong, expired or used code");
    }

    private static AuthException badCredentials() {
        return new AuthException("INVALID_CREDENTIALS", 401, "Sign-in failed");
    }

    private static void requireActive(String status) {
        if (!"ACTIVE".equals(status)) {
            throw new AuthException("ACCOUNT_SUSPENDED", 403, "This account is not active");
        }
    }
}
