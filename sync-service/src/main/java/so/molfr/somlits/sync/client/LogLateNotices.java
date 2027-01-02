package so.molfr.somlits.sync.client;

import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stand-in until the notification service exists: nothing reaches the supervisor. */
@Component
class LogLateNotices implements LateNotices {
    private static final Logger log = LoggerFactory.getLogger(LogLateNotices.class);

    @Override
    public void lateTablet(String device, UUID officerId, String district, Instant lastSyncAt) {
        log.warn("Tablet {} in district {} has not synced since {}", device, district, lastSyncAt);
    }
}
