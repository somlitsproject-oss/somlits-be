package so.molfr.somlits.sync.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.sync.client.LateNotices;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.sync.model.LateDevice;
import so.molfr.somlits.sync.repository.DeviceRepository;

/** Reports each tablet once when it has not synced for the reminder time. */
@Service
public class LateService {
    private static final int PER_RUN = 500;

    private final DeviceRepository devices;
    private final LateNotices notices;
    private final RemoteSettings settings;
    private final Clock clock;

    public LateService(DeviceRepository devices, LateNotices notices, RemoteSettings settings, Clock clock) {
        this.devices = devices;
        this.notices = notices;
        this.settings = settings;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${somlits.sync.job-delay:PT1M}", fixedDelayString = "PT1H")
    @Transactional
    public void run() {
        Instant now = clock.instant();
        Instant before = now.minus(Duration.ofDays(settings.number(Key.SYNC_REMIND_DAYS)));
        for (LateDevice device : devices.takeLate(before, now, PER_RUN)) {
            notices.lateTablet(device.getNumber(), device.getOfficerId(), device.getDistrict(), device.getLastSyncAt());
        }
    }
}
