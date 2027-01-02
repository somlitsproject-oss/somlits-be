package so.molfr.somlits.sync.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.sync.model.Assignment;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.DevicePage;
import so.molfr.somlits.sync.model.Enrolment;
import so.molfr.somlits.sync.model.NewDevice;
import so.molfr.somlits.sync.service.DeviceService;

/** For the MoLFR administrator in the Ministry Portal. */
@RestController
public class DeviceController {
    private final DeviceService devices;

    public DeviceController(DeviceService devices) {
        this.devices = devices;
    }

    @PostMapping("/v1/devices")
    @ResponseStatus(HttpStatus.CREATED)
    public Device add(@RequestBody NewDevice request) {
        return devices.add(request);
    }

    @GetMapping("/v1/devices")
    public DevicePage list(@RequestParam(required = false) String after) {
        return devices.list(after);
    }

    @GetMapping("/v1/devices/{number}")
    public Device view(@PathVariable String number) {
        return devices.view(number);
    }

    @PostMapping("/v1/devices/{number}/enrol")
    public Enrolment enrol(@PathVariable String number) {
        return devices.enrol(number);
    }

    @PostMapping("/v1/devices/{number}/assign")
    public Device assign(@PathVariable String number, @RequestBody Assignment request) {
        return devices.assign(number, request);
    }

    @PostMapping("/v1/devices/{number}/lost")
    public Device lost(@PathVariable String number) {
        return devices.lost(number);
    }

    @PostMapping("/v1/devices/{number}/retire")
    public Device retire(@PathVariable String number) {
        return devices.retire(number);
    }
}
