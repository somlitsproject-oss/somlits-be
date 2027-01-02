package so.molfr.somlits.sync.controller;

import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.DeviceCheck;
import so.molfr.somlits.sync.model.TmpLink;
import so.molfr.somlits.sync.repository.DeviceRepository;
import so.molfr.somlits.sync.repository.QueueRepository;

/** What the other services ask; /internal needs the internal key. */
@RestController
public class InternalSyncController {
    private final DeviceRepository devices;
    private final QueueRepository queue;

    public InternalSyncController(DeviceRepository devices, QueueRepository queue) {
        this.devices = devices;
        this.queue = queue;
    }

    @GetMapping("/internal/devices/{number}")
    public DeviceCheck device(@PathVariable String number, @RequestParam UUID accountId) {
        Device device = devices.find(number);
        if (device == null) {
            return new DeviceCheck(number, "UNKNOWN", false);
        }
        boolean allowed = device.getStatus().equals("ACTIVE") && accountId.equals(device.getOfficerId());
        return new DeviceCheck(number, device.getStatus(), allowed);
    }

    @GetMapping("/internal/tmp-links/{tempNumber}")
    public TmpLink link(@PathVariable String tempNumber) {
        String permanent = queue.permanentNumber(tempNumber);
        if (permanent == null) {
            throw new SyncException("NOT_FOUND", 404, "No permanent number yet");
        }
        return new TmpLink(tempNumber, permanent);
    }
}
