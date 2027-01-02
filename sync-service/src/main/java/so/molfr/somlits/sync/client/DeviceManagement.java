package so.molfr.somlits.sync.client;

/** Google's Android device management, once MoLFR has an account. */
public interface DeviceManagement {
    String enrolmentCode(String deviceNumber);

    void lockAndWipe(String deviceNumber);
}
