package so.molfr.somlits.sync.model;

import java.time.Instant;
import java.util.UUID;

public class QueuedRecord {
    private long ordinal;
    private UUID syncId;
    private String type;
    private String tempNumber;
    private String flags;
    private UUID officerId;
    private String district;
    private Instant capturedAt;
    private Instant receivedAt;
    private String body;

    public QueuedRecord() {
    }

    public QueuedRecord(long ordinal, UUID syncId, String type, String tempNumber, String flags, UUID officerId, String district, Instant capturedAt, Instant receivedAt, String body) {
        this.ordinal = ordinal;
        this.syncId = syncId;
        this.type = type;
        this.tempNumber = tempNumber;
        this.flags = flags;
        this.officerId = officerId;
        this.district = district;
        this.capturedAt = capturedAt;
        this.receivedAt = receivedAt;
        this.body = body;
    }

    public long getOrdinal() {
        return ordinal;
    }

    public void setOrdinal(long ordinal) {
        this.ordinal = ordinal;
    }

    public UUID getSyncId() {
        return syncId;
    }

    public void setSyncId(UUID syncId) {
        this.syncId = syncId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getTempNumber() {
        return tempNumber;
    }

    public void setTempNumber(String tempNumber) {
        this.tempNumber = tempNumber;
    }

    public String getFlags() {
        return flags;
    }

    public void setFlags(String flags) {
        this.flags = flags;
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

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }
}
