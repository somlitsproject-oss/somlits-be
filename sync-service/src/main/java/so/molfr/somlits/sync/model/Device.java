package so.molfr.somlits.sync.model;

import java.time.Instant;
import java.util.UUID;

public class Device {
    private String number;
    private String serial;
    private String model;
    private String status;
    private UUID officerId;
    private String district;
    private int appVersion;
    private int waiting;
    private Instant lastSyncAt;
    private String publicKey;

    public Device() {
    }

    public Device(String number, String serial, String model, String status, UUID officerId, String district, int appVersion, int waiting, Instant lastSyncAt, String publicKey) {
        this.number = number;
        this.serial = serial;
        this.model = model;
        this.status = status;
        this.officerId = officerId;
        this.district = district;
        this.appVersion = appVersion;
        this.waiting = waiting;
        this.lastSyncAt = lastSyncAt;
        this.publicKey = publicKey;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public String getSerial() {
        return serial;
    }

    public void setSerial(String serial) {
        this.serial = serial;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public UUID getOfficerId() {
        return officerId;
    }

    public void setOfficerId(UUID officerId) {
        this.officerId = officerId;
    }

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }

    public int getAppVersion() {
        return appVersion;
    }

    public void setAppVersion(int appVersion) {
        this.appVersion = appVersion;
    }

    public int getWaiting() {
        return waiting;
    }

    public void setWaiting(int waiting) {
        this.waiting = waiting;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(Instant lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }
}
