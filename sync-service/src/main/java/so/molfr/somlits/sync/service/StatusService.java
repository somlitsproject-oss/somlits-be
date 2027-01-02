package so.molfr.somlits.sync.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.DeviceStatus;
import so.molfr.somlits.sync.model.StatusPage;
import so.molfr.somlits.sync.repository.DeviceRepository;

/** Who has synced and what is still waiting, for supervisors and the Ministry. */
@Service
public class StatusService {
    private static final int PAGE = 100;

    private final DeviceRepository devices;
    private final RemoteSettings settings;
    private final Clock clock;

    public StatusService(DeviceRepository devices, RemoteSettings settings, Clock clock) {
        this.devices = devices;
        this.settings = settings;
        this.clock = clock;
    }

    public StatusPage status(String district, String after) {
        requireReader(district);
        String from = "";
        if (after != null) {
            from = after;
        }
        Instant lateBefore = clock.instant().minus(Duration.ofHours(settings.number(Key.SYNC_WARN_HOURS)));
        List<DeviceStatus> items = devices.status(district, from, lateBefore, PAGE);
        String next = null;
        if (items.size() == PAGE) {
            next = items.get(PAGE - 1).getNumber();
        }
        return new StatusPage(items, next);
    }

    /** R21 and R22 see the country; a district supervisor (R13) sees their own district. */
    private void requireReader(String district) {
        if (district != null && !district.matches("\\d{4}")) {
            throw new SyncException("BAD_VALUE", 422, "A district has four digits");
        }
        if (Caller.has("R21", Scope.NATIONAL, settings) || Caller.has("R22", Scope.NATIONAL, settings)) {
            return;
        }
        Scope area = Scope.NATIONAL;
        if (district != null) {
            area = Scope.district(district);
        }
        Caller.require("R13", area, settings);
    }
}
