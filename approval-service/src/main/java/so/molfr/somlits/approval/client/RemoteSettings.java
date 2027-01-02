package so.molfr.somlits.approval.client;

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
 * or the built-in one, which keeps approval switched on.
 */
@Component
public class RemoteSettings implements SettingsClient, OrgClient {
    private static final Logger log = LoggerFactory.getLogger(RemoteSettings.class);
    private static final Duration CACHE_TIME = Duration.ofSeconds(60);
    private static final int CACHE_SIZE = 10_000;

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

    public RemoteSettings(@Value("${somlits.services.settings}") String url,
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
        if (key.type() == Boolean.class) {
            // Only the word "false" switches approval off.
            return key.type().cast(!"false".equalsIgnoreCase(raw));
        }
        try {
            return key.type().cast(Integer.valueOf(raw));
        } catch (NumberFormatException e) {
            log.warn("Setting {} is unreadable; using the default", key.name());
            return key.type().cast(Integer.valueOf(key.fallback()));
        }
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        return Optional.ofNullable(read("/internal/regions/" + regionCode + "/state", "state", null));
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
        if (cache.size() >= CACHE_SIZE) {
            cache.clear();
        }
        cache.put(path, new CachedValue(value, now));
        return value;
    }
}
