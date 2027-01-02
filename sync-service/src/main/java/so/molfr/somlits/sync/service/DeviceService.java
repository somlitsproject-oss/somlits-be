package so.molfr.somlits.sync.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.sync.client.DeviceManagement;
import so.molfr.somlits.sync.client.DeviceNumbers;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Assignment;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.DevicePage;
import so.molfr.somlits.sync.model.Enrolment;
import so.molfr.somlits.sync.model.NewDevice;
import so.molfr.somlits.sync.repository.DeviceRepository;

/** The tablet register, screen W-06. */
@Service
public class DeviceService {
    private static final String ADMIN = "R21";
    private static final String AUDITOR = "R22";
    private static final int PAGE = 100;
    private static final Logger log = LoggerFactory.getLogger(DeviceService.class);

    private final DeviceRepository devices;
    private final DeviceNumbers numbers;
    private final DeviceManagement management;
    private final RemoteSettings regions;
    private final AuditClient audit;
    private final Clock clock;

    public DeviceService(DeviceRepository devices, DeviceNumbers numbers, DeviceManagement management,
                         RemoteSettings regions, AuditClient audit, Clock clock) {
        this.devices = devices;
        this.numbers = numbers;
        this.management = management;
        this.regions = regions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public Device add(NewDevice request) {
        requireAdmin(Scope.NATIONAL);
        String serial = request.getSerial();
        String model = request.getModel();
        if (serial == null || !serial.matches("[A-Za-z0-9-]{1,40}") || model == null || model.isBlank()
                || model.length() > 60) {
            throw new SyncException("BAD_VALUE", 422, "Give a serial number and a model");
        }
        if (devices.serialExists(serial)) {
            throw new SyncException("DEVICE_EXISTS", 409, "This serial number is already registered");
        }
        String number = numbers.next("sync-device-" + serial, Caller.access().accountId().toString());
        devices.add(number, serial, model, clock.instant());
        record(number, "ADDED", null, null);
        return devices.find(number);
    }

    public Device view(String number) {
        requireReader();
        Device device = devices.find(number);
        if (device == null) {
            throw unknown();
        }
        device.setPublicKey(null);
        return device;
    }

    public DevicePage list(String after) {
        requireReader();
        String from = "";
        if (after != null) {
            from = after;
        }
        List<Device> items = devices.page(from, PAGE);
        for (Device device : items) {
            device.setPublicKey(null);
        }
        String next = null;
        if (items.size() == PAGE) {
            next = items.get(PAGE - 1).getNumber();
        }
        return new DevicePage(items, next);
    }

    @Transactional
    public Enrolment enrol(String number) {
        requireAdmin(Scope.NATIONAL);
        Device device = locked(number);
        requireStatus(device, "RECEIVED", "ENROLLED");
        String code = management.enrolmentCode(number);
        devices.setStatus(number, "ENROLLED");
        record(number, "ENROLLED", device.getOfficerId(), device.getDistrict());
        return new Enrolment("ENROLLED", code);
    }

    @Transactional
    public Device assign(String number, Assignment request) {
        String district = request.getDistrict();
        if (request.getOfficerId() == null || district == null || !district.matches("\\d{4}")) {
            throw new SyncException("BAD_VALUE", 422, "Give an officer and a four-digit district");
        }
        requireAdmin(Scope.district(district));
        Device device = locked(number);
        requireStatus(device, "ENROLLED", "ACTIVE");
        devices.assign(number, request.getOfficerId(), district);
        record(number, "ASSIGNED", request.getOfficerId(), district);
        return view(number);
    }

    @Transactional
    public Device lost(String number) {
        Device device = locked(number);
        requireAdmin(areaOf(device));
        requireStatus(device, "RECEIVED", "ENROLLED", "ACTIVE", "LOST");
        devices.setStatus(number, "LOST");
        record(number, "LOST", device.getOfficerId(), device.getDistrict());
        try {
            management.lockAndWipe(number);
        } catch (RuntimeException e) {
            // The block must stand. Marking the tablet lost again sends the wipe again.
            log.error("Tablet {} is blocked but the wipe could not be sent", number, e);
            record(number, "WIPE_FAILED", device.getOfficerId(), device.getDistrict());
        }
        return view(number);
    }

    @Transactional
    public Device retire(String number) {
        requireAdmin(Scope.NATIONAL);
        Device device = locked(number);
        devices.setStatus(number, "RETIRED");
        record(number, "RETIRED", device.getOfficerId(), device.getDistrict());
        return view(number);
    }

    void record(String number, String event, UUID officerId, String district) {
        devices.history(number, event, officerId, district, Caller.access().accountId(), clock.instant());
        audit.record(AuditEvent.of("SYNC_DEVICE_" + event).record("DEVICE", number)
                .district(district).build());
    }

    private Device locked(String number) {
        Device device = devices.lock(number);
        if (device == null) {
            throw unknown();
        }
        return device;
    }

    private static SyncException unknown() {
        return new SyncException("NOT_FOUND", 404, "No such tablet");
    }

    private static Scope areaOf(Device device) {
        if (device.getDistrict() == null) {
            return Scope.NATIONAL;
        }
        return Scope.district(device.getDistrict());
    }

    private static void requireStatus(Device device, String... allowed) {
        for (String status : allowed) {
            if (status.equals(device.getStatus())) {
                return;
            }
        }
        throw new SyncException("BAD_STATUS", 409, "The tablet is " + device.getStatus());
    }

    private void requireAdmin(Scope area) {
        Caller.require(ADMIN, area, regions);
    }

    private void requireReader() {
        if (!Caller.has(ADMIN, Scope.NATIONAL, regions)) {
            Caller.require(AUDITOR, Scope.NATIONAL, regions);
        }
    }
}
