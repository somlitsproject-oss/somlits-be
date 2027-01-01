package so.molfr.somlits.platform;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;

/** Asks the auth service what a user may do. Every service except auth itself uses this. */
@Component
@ConditionalOnProperty("somlits.services.auth")
public class RemoteAccessClient implements AccessClient {
    private static final Logger log = LoggerFactory.getLogger(RemoteAccessClient.class);
    private static final Duration CACHE = Duration.ofSeconds(60);

    private record Cached(Access access, Instant loaded) {}

    private final RestClient auth;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    RemoteAccessClient(@Value("${somlits.services.auth}") String url,
                       @Value("${somlits.internal-key}") String key, Clock clock) {
        this.auth = PlatformConfig.serviceClient(url, key);
        this.clock = clock;
    }

    @Override
    public Access accessOf(String issuer, String subject) {
        return accessOf(issuer, subject, null);
    }

    @Override
    public Access accessOf(String issuer, String subject, String sessionId) {
        Instant now = clock.instant();
        String id = issuer + "|" + subject + "|" + sessionId;
        Cached c = cache.get(id);
        if (c != null && !now.isBefore(c.loaded()) && now.isBefore(c.loaded().plus(CACHE))) return c.access();
        try {
            Access access = (sessionId == null
                    ? auth.get().uri("/internal/access?issuer={i}&subject={s}", issuer, subject)
                    : auth.get().uri("/internal/access?issuer={i}&subject={s}&sid={d}", issuer, subject, sessionId))
                    .retrieve().body(Access.class);
            if (cache.size() > 10_000) cache.clear(); // one entry per session, so it must not grow for ever
            if (access.accountId() != null) cache.put(id, new Cached(access, now));
            return access;
        } catch (RestClientException e) {
            log.error("Auth service unreachable; refusing access", e);
            return Access.UNAVAILABLE; // fail closed
        }
    }
}
