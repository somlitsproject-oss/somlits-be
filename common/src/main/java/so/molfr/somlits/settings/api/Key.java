package so.molfr.somlits.settings.api;

import java.time.Duration;

/** A typed setting name, so a number cannot be read as text. Add one constant per new setting. */
public record Key<T>(String name, Class<T> type, String fallback) {
    public static final Key<Integer> PIN_MAX_ATTEMPTS = new Key<>("auth.pin.max-attempts", Integer.class, "5");
    public static final Key<Duration> PIN_LOCK = new Key<>("auth.pin.lock-duration", Duration.class, "PT15M");
    public static final Key<Integer> OTP_LENGTH = new Key<>("auth.otp.length", Integer.class, "6");
    public static final Key<Duration> OTP_TTL = new Key<>("auth.otp.ttl", Duration.class, "PT5M");
    public static final Key<Integer> OTP_MAX_ATTEMPTS = new Key<>("auth.otp.max-attempts", Integer.class, "5");
    public static final Key<Integer> OTP_MAX_SENDS = new Key<>("auth.otp.max-sends-per-hour", Integer.class, "3");
    public static final Key<Duration> ACCESS_TTL = new Key<>("auth.access-token.ttl", Duration.class, "PT15M");
    public static final Key<Duration> REFRESH_TTL = new Key<>("auth.refresh-token.ttl", Duration.class, "P30D");
    public static final Key<Integer> PIN_LOCKS_BEFORE_RESET =
            new Key<>("auth.pin.locks-before-reset", Integer.class, "3");
    public static final Key<Duration> SESSION_MAX = new Key<>("auth.session.max-age", Duration.class, "P90D");
    public static final Key<Boolean> SELF_REGISTRATION = new Key<>("registration.self-service.enabled", Boolean.class, "true");
    public static final Key<Integer> SYNC_WARN_HOURS =
            new Key<>("sync.warn-hours", Integer.class, "24");
    public static final Key<Integer> SYNC_REMIND_DAYS =
            new Key<>("sync.remind-days", Integer.class, "7");
    public static final Key<Integer> SYNC_BLOCK_DAYS =
            new Key<>("sync.block-days", Integer.class, "14");
    public static final Key<Integer> SYNC_MIN_APP_VERSION =
            new Key<>("sync.min-app-version", Integer.class, "0");
    public static final Key<Integer> SYNC_MEDICINE_LIST_DAYS =
            new Key<>("sync.list-age.medicine-days", Integer.class, "7");
    public static final Key<Integer> SYNC_OTHER_LIST_DAYS =
            new Key<>("sync.list-age.other-days", Integer.class, "30");
}
