package so.molfr.somlits.sync.client;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stand-in until MoLFR has an Android Enterprise account: nothing is sent to Google. */
@Component
class LogDeviceManagement implements DeviceManagement {
    private static final Logger log = LoggerFactory.getLogger(LogDeviceManagement.class);

    @Override
    public String enrolmentCode(String deviceNumber) {
        log.warn("No device management account: enrolment code for {} is a placeholder", deviceNumber);
        return "NOT-CONNECTED-" + UUID.randomUUID();
    }

    @Override
    public void lockAndWipe(String deviceNumber) {
        log.error("No device management account: {} must be wiped by hand", deviceNumber);
    }
}
