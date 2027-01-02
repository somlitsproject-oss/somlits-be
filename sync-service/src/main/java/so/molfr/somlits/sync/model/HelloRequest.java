package so.molfr.somlits.sync.model;

import java.time.Instant;

public class HelloRequest {
    private int appVersion;
    private Instant deviceTime;
    private int waiting;

    public HelloRequest() {
    }

    public HelloRequest(int appVersion, Instant deviceTime, int waiting) {
        this.appVersion = appVersion;
        this.deviceTime = deviceTime;
        this.waiting = waiting;
    }

    public int getAppVersion() {
        return appVersion;
    }

    public void setAppVersion(int appVersion) {
        this.appVersion = appVersion;
    }

    public Instant getDeviceTime() {
        return deviceTime;
    }

    public void setDeviceTime(Instant deviceTime) {
        this.deviceTime = deviceTime;
    }

    public int getWaiting() {
        return waiting;
    }

    public void setWaiting(int waiting) {
        this.waiting = waiting;
    }
}
