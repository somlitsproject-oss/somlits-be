package so.molfr.somlits.sync.model;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public class Delivery {
    private String device;
    private UUID officerId;
    private String district;
    private UUID syncId;
    private String type;
    private Instant capturedAt;
    private Instant receivedAt;
    private String flags;
    private String tempNumber;
    private Map<String,String> resolved;
    private JsonNode record;

    public Delivery() {
    }

    public Delivery(String device, UUID officerId, String district, UUID syncId, String type, Instant capturedAt, Instant receivedAt, String flags, String tempNumber, Map<String,String> resolved, JsonNode record) {
        this.device = device;
        this.officerId = officerId;
        this.district = district;
        this.syncId = syncId;
        this.type = type;
        this.capturedAt = capturedAt;
        this.receivedAt = receivedAt;
        this.flags = flags;
        this.tempNumber = tempNumber;
        this.resolved = resolved;
        this.record = record;
    }

    public String getDevice() {
        return device;
    }

    public void setDevice(String device) {
        this.device = device;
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

    public String getFlags() {
        return flags;
    }

    public void setFlags(String flags) {
        this.flags = flags;
    }

    public String getTempNumber() {
        return tempNumber;
    }

    public void setTempNumber(String tempNumber) {
        this.tempNumber = tempNumber;
    }

    public Map<String,String> getResolved() {
        return resolved;
    }

    public void setResolved(Map<String,String> resolved) {
        this.resolved = resolved;
    }

    public JsonNode getRecord() {
        return record;
    }

    public void setRecord(JsonNode record) {
        this.record = record;
    }
}
