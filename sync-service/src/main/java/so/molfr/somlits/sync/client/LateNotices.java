package so.molfr.somlits.sync.client;

import java.time.Instant;
import java.util.UUID;

/** Tells a supervisor that a tablet has not synced; the notification service will send it. */
public interface LateNotices {
    void lateTablet(String device, UUID officerId, String district, Instant lastSyncAt);
}
