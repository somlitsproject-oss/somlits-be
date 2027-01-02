package so.molfr.somlits.sync.model;

import java.time.Instant;
import java.util.UUID;

public class LateDevice {
    private String number;
    private UUID officerId;
    private String district;
    private Instant lastSyncAt;

    public LateDevice() {
    }

    public LateDevice(String number, UUID officerId, String district, Instant lastSyncAt) {
        this.number = number;
        this.officerId = officerId;
        this.district = district;
        this.lastSyncAt = lastSyncAt;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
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

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(Instant lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }
}
