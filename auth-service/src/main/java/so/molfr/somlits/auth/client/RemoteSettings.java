package so.molfr.somlits.auth.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.platform.PlatformConfig;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.OrgClient;
import so.molfr.somlits.settings.api.SettingsClient;

/**
 * Reads the settings service, cached for 60 seconds. If it is down, the last value seen is used,
 * or the built-in default, so sign-in keeps working with safe rules.
 */
@Component
class RemoteSettings implements SettingsClient, OrgClient {
    private static final Logger log = LoggerFactory.getLogger(RemoteSettings.class);
    private static final Duration CACHE_TIME = Duration.ofSeconds(60);

    /** The lowest and highest value accepted for each sign-in rule, whatever the settings service says. */
    private static final Map<Key<?>, List<String>> LIMITS = Map.of(
            Key.PIN_MAX_ATTEMPTS, List.of("1", "5"), // FR-UR-55: locked after 5 wrong tries
            Key.PIN_LOCK, List.of("PT1M", "P1D"),
            Key.PIN_LOCKS_BEFORE_RESET, List.of("1", "5"),
            Key.SESSION_MAX, List.of("P1D", "P180D"),
            Key.OTP_LENGTH, List.of("6", "8"),
            Key.OTP_TTL, List.of("PT1M", "PT15M"),
            Key.OTP_MAX_ATTEMPTS, List.of("1", "5"),
            Key.OTP_MAX_SENDS, List.of("1", "10"),
            Key.ACCESS_TTL, List.of("PT1M", "PT1H"),
            Key.REFRESH_TTL, List.of("PT1H", "P90D"));

    /** A value read from the settings service, and when. */
    private static class CachedValue {
        private final String value;
        private final Instant loaded;

        CachedValue(String value, Instant loaded) {
            this.value = value;
            this.loaded = loaded;
        }
    }

    private final RestClient settings;
    private final Clock clock;
    private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();

    RemoteSettings(@Value("${somlits.services.settings}") String url,
                   @Value("${somlits.internal-key}") String key, Clock clock) {
        this.settings = PlatformConfig.serviceClient(url, key);
        this.clock = clock;
    }

    @Override
    public <T> T get(Key<T> key) {
        return get(key, null);
    }

    @Override
    public <T> T get(Key<T> key, String districtCode) {
        String path = "/internal/settings/" + key.name();
        if (districtCode != null) {
            path = path + "?district=" + districtCode;
        }
        String raw = read(path, "value", key.fallback());
        return safe(key, raw);
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        String state = read("/internal/regions/" + regionCode + "/state", "state", null);
        return Optional.ofNullable(state);
    }

    @Override
    public Optional<UUID> officeFor(String districtCode) {
        String office = read("/internal/districts/" + districtCode + "/office", "office", null);
        if (office == null) {
            return Optional.empty();
        }
        return Optional.of(UUID.fromString(office));
    }

    private String read(String path, String field, String fallback) {
        Instant now = clock.instant();
        CachedValue cached = cache.get(path);
        if (cached != null && !now.isBefore(cached.loaded) && now.isBefore(cached.loaded.plus(CACHE_TIME))) {
            return cached.value;
        }
        String value;
        try {
            Map<?, ?> body = settings.get().uri(path).retrieve().body(Map.class);
            value = (String) body.get(field);
        } catch (RestClientException e) {
            log.warn("Settings service unreachable for {}", path);
            value = fallback;
            if (cached != null) {
                value = cached.value;
            }
        }
        cache.put(path, new CachedValue(value, now));
        return value;
    }

    /** An unreadable value falls back to the built-in one; one outside the limits is pulled back in. */
    static <T> T safe(Key<T> key, String raw) {
        Object value;
        try {
            value = parse(key.type(), raw);
        } catch (RuntimeException e) {
            log.warn("Setting {} is unreadable; using the default", key.name());
            value = parse(key.type(), key.fallback());
        }
        List<String> limit = LIMITS.get(key);
        if (limit != null) {
            Object lowest = parse(key.type(), limit.get(0));
            Object highest = parse(key.type(), limit.get(1));
            if (compare(value, lowest) < 0) {
                value = lowest;
            } else if (compare(value, highest) > 0) {
                value = highest;
            }
        }
        return key.type().cast(value);
    }

    /** Both values are numbers or both are durations, so they can be compared. */
    @SuppressWarnings("unchecked")
    private static int compare(Object first, Object second) {
        return ((Comparable<Object>) first).compareTo(second);
    }

    private static Object parse(Class<?> type, String raw) {
        if (type == Integer.class) {
            return Integer.valueOf(raw);
        }
        if (type == Duration.class) {
            return Duration.parse(raw);
        }
        if (type == Boolean.class) {
            return Boolean.valueOf(raw);
        }
        return raw;
    }
}
