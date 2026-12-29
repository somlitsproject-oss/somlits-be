package so.molfr.somlits.auth.infra;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
    private static final Duration CACHE = Duration.ofSeconds(60);

    private record Cached(String value, Instant loaded) {}

    private final RestClient settings;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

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
        String path = "/internal/settings/" + key.name() + (districtCode == null ? "" : "?district=" + districtCode);
        String raw = read(path, "value", key.fallback());
        return key.type().cast(parse(key.type(), raw));
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        return Optional.ofNullable(read("/internal/regions/" + regionCode + "/state", "state", null));
    }

    @Override
    public Optional<UUID> officeFor(String districtCode) {
        return Optional.ofNullable(read("/internal/districts/" + districtCode + "/office", "office", null))
                .map(UUID::fromString);
    }

    private String read(String path, String field, String fallback) {
        Instant now = clock.instant();
        Cached c = cache.get(path);
        if (c != null && !now.isBefore(c.loaded()) && now.isBefore(c.loaded().plus(CACHE))) return c.value();
        String value;
        try {
            value = (String) settings.get().uri(path).retrieve().body(Map.class).get(field);
        } catch (RestClientException e) {
            log.warn("Settings service unreachable for {}", path);
            value = c != null ? c.value() : fallback;
        }
        cache.put(path, new Cached(value, now));
        return value;
    }

    private static Object parse(Class<?> type, String raw) {
        if (type == Integer.class) return Integer.valueOf(raw);
        if (type == Duration.class) return Duration.parse(raw);
        if (type == Boolean.class) return Boolean.valueOf(raw);
        return raw;
    }
}
