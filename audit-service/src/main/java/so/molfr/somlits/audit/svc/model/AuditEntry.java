package so.molfr.somlits.audit.svc.model;

import java.time.Instant;
import java.util.UUID;

/** One entry as shown in a search result. */
public class AuditEntry {
    private final UUID entryId;
    private final String eventNo;
    private final Instant occurredAt;
    private final String action;
    private final String outcome;
    private final UUID actorId;
    private final String actorLabel;
    private final String actorRole;
    private final String channel;
    private final String deviceId;
    private final Double latitude;
    private final Double longitude;
    private final String districtCode;
    private final String recordType;
    private final String recordId;

    public AuditEntry(UUID entryId,
            String eventNo,
            Instant occurredAt,
            String action,
            String outcome,
            UUID actorId,
            String actorLabel,
            String actorRole,
            String channel,
            String deviceId,
            Double latitude,
            Double longitude,
            String districtCode,
            String recordType,
            String recordId) {
        this.entryId = entryId;
        this.eventNo = eventNo;
        this.occurredAt = occurredAt;
        this.action = action;
        this.outcome = outcome;
        this.actorId = actorId;
        this.actorLabel = actorLabel;
        this.actorRole = actorRole;
        this.channel = channel;
        this.deviceId = deviceId;
        this.latitude = latitude;
        this.longitude = longitude;
        this.districtCode = districtCode;
        this.recordType = recordType;
        this.recordId = recordId;
    }

    public UUID getEntryId() {
        return entryId;
    }

    public String getEventNo() {
        return eventNo;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public String getAction() {
        return action;
    }

    public String getOutcome() {
        return outcome;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getActorLabel() {
        return actorLabel;
    }

    public String getActorRole() {
        return actorRole;
    }

    public String getChannel() {
        return channel;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public String getDistrictCode() {
        return districtCode;
    }

    public String getRecordType() {
        return recordType;
    }

    public String getRecordId() {
        return recordId;
    }
}
