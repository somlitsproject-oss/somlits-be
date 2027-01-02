package so.molfr.somlits.sync.service;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.HelloRequest;
import so.molfr.somlits.sync.model.KeyRequest;
import so.molfr.somlits.sync.model.KeyResult;
import so.molfr.somlits.sync.model.Limits;
import so.molfr.somlits.sync.model.ResultPage;
import so.molfr.somlits.sync.model.SyncResult;
import so.molfr.somlits.sync.repository.DeviceRepository;
import so.molfr.somlits.sync.repository.QueueRepository;
import so.molfr.somlits.sync.util.BatchCrypto;
import so.molfr.somlits.sync.util.Keys;

/** What a tablet does for itself: register its key, prove who it is, and hear the limits. */
@Service
public class TabletService {
    private static final int RESULT_PAGE = 500;

    private final DeviceRepository devices;
    private final QueueRepository queue;
    private final DeviceService register;
    private final RemoteSettings settings;
    private final BatchCrypto crypto;
    private final Clock clock;

    public TabletService(DeviceRepository devices, QueueRepository queue, DeviceService register, RemoteSettings settings,
                         BatchCrypto crypto, Clock clock) {
        this.devices = devices;
        this.queue = queue;
        this.register = register;
        this.settings = settings;
        this.crypto = crypto;
        this.clock = clock;
    }

    /** Once, by the assigned officer, signed in online. */
    @Transactional
    public KeyResult registerKey(String number, KeyRequest request) {
        Device device = devices.lock(number);
        requireOfficer(device);
        if (device.getStatus().equals("ACTIVE")) {
            throw new SyncException("KEY_ALREADY_SET", 409, "This tablet has its key; assign it again to replace it");
        }
        if (!device.getStatus().equals("ENROLLED")) {
            throw blocked();
        }
        if (Keys.tabletKey(request.getPublicKey()) == null) {
            throw new SyncException("BAD_VALUE", 422, "Send a P-256 public key");
        }
        devices.setKey(number, request.getPublicKey(), clock.instant());
        register.record(number, "KEY_REGISTERED", device.getOfficerId(), device.getDistrict());
        return new KeyResult("ACTIVE", crypto.publicKey());
    }

    /** The tablet's signature on this request, checked against the officer who is signed in. */
    public Device check(String number, String signature, String method, String path, byte[] body) {
        Device device = devices.find(number);
        requireOfficer(device);
        if (!device.getStatus().equals("ACTIVE")) {
            throw blocked();
        }
        if (!Keys.signedBy(device.getPublicKey(), signature, method, path, body)) {
            throw new SyncException("BAD_SIGNATURE", 403, "The tablet's signature does not match");
        }
        return device;
    }

    @Transactional
    public Limits hello(Device device, HelloRequest request) {
        devices.reported(device.getNumber(), Math.max(0, request.getAppVersion()), Math.max(0, request.getWaiting()));
        devices.synced(device.getNumber(), clock.instant());
        return new Limits(settings.number(Key.SYNC_WARN_HOURS), settings.number(Key.SYNC_REMIND_DAYS),
                settings.number(Key.SYNC_BLOCK_DAYS), settings.number(Key.SYNC_MEDICINE_LIST_DAYS),
                settings.number(Key.SYNC_OTHER_LIST_DAYS), clock.instant());
    }

    /** What became of the tablet's records, oldest decision first, after the last one it has seen. */
    public ResultPage results(Device device, long after) {
        List<SyncResult> items = queue.results(device.getNumber(), device.getOfficerId(), after, RESULT_PAGE);
        long next = after;
        if (!items.isEmpty()) {
            next = items.get(items.size() - 1).getSeq();
        }
        return new ResultPage(items, next);
    }

    private void requireOfficer(Device device) {
        if (device == null) {
            throw new SyncException("DEVICE_UNKNOWN", 403, "This tablet is not registered");
        }
        if (!Caller.access().accountId().equals(device.getOfficerId())) {
            throw new SyncException("NOT_YOUR_DEVICE", 403, "This tablet is not assigned to you");
        }
        if (!worksIn(device.getDistrict())) {
            throw new SyncException("OUT_OF_AREA", 403, "You have no role in this tablet's district");
        }
    }

    /** Any role will do: which ones may work on a tablet is for MoLFR to say. */
    private boolean worksIn(String district) {
        for (Grant grant : Caller.access().grants()) {
            if (grant.scope().covers(Scope.district(district), settings)) {
                return true;
            }
        }
        return false;
    }

    private static SyncException blocked() {
        return new SyncException("DEVICE_BLOCKED", 403, "This tablet may not send data");
    }
}
