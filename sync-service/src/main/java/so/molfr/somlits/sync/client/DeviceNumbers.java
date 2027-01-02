package so.molfr.somlits.sync.client;

public interface DeviceNumbers {
    /** The next TAB number from the ID service; the same key gives the same number. */
    String next(String requestKey, String issuedBy);
}
