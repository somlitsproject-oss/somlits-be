package so.molfr.somlits.sync.model;

import java.time.Instant;
import java.util.UUID;

public class DeviceStatus {
    private String number;
    private String district;
    private UUID officerId;
    private Instant lastSyncAt;
    private int waiting;
    private int processing;
    private int refused;
    private boolean late;

    public DeviceStatus() {
    }

    public DeviceStatus(String number, String district, UUID officerId, Instant lastSyncAt, int waiting, int processing, int refused, boolean late) {
        this.number = number;
        this.district = district;
        this.officerId = officerId;
        this.lastSyncAt = lastSyncAt;
        this.waiting = waiting;
        this.processing = processing;
        this.refused = refused;
        this.late = late;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }

    public UUID getOfficerId() {
        return officerId;
    }

    public void setOfficerId(UUID officerId) {
        this.officerId = officerId;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(Instant lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }

    public int getWaiting() {
        return waiting;
    }

    public void setWaiting(int waiting) {
        this.waiting = waiting;
    }

    public int getProcessing() {
        return processing;
    }

    public void setProcessing(int processing) {
        this.processing = processing;
    }

    public int getRefused() {
        return refused;
    }

    public void setRefused(int refused) {
        this.refused = refused;
    }

    public boolean isLate() {
        return late;
    }

    public void setLate(boolean late) {
        this.late = late;
    }
}
