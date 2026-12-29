package so.molfr.somlits.audit;

import java.time.Instant;
import java.util.UUID;

/**
 * One thing one actor did. Only action is required: the audit module fills time, actor,
 * channel, IP and correlation ID from the current request when left empty.
 * Never put a name, phone, national ID, PIN, code or token in oldValue or newValue.
 */
public record AuditEvent(UUID entryId, Instant occurredAt, String action, Outcome outcome,
                         UUID actorId, String actorLabel, String actorRole, String channel, String deviceId,
                         String ipAddress, Double latitude, Double longitude, String districtCode,
                         String recordType, String recordId, String oldValue, String newValue,
                         String reason, String correlationId) {

    public enum Outcome { SUCCESS, DENIED, FAILED }

    public static Builder of(String action) { return new Builder(action); }

    public static final class Builder {
        private UUID entryId;
        private Instant occurredAt;
        private final String action;
        private Outcome outcome = Outcome.SUCCESS;
        private UUID actorId;
        private String actorLabel, actorRole, channel, deviceId, ipAddress, districtCode;
        private Double latitude, longitude;
        private String recordType, recordId, oldValue, newValue, reason, correlationId;

        private Builder(String action) { this.action = action; }

        public Builder entryId(UUID v) { entryId = v; return this; }
        public Builder occurredAt(Instant v) { occurredAt = v; return this; }
        public Builder outcome(Outcome v) { outcome = v; return this; }
        public Builder actor(UUID id, String label) { actorId = id; actorLabel = label; return this; }
        public Builder actorRole(String v) { actorRole = v; return this; }
        public Builder device(String channelName, String id) { channel = channelName; deviceId = id; return this; }
        public Builder gps(double lat, double lon) { latitude = lat; longitude = lon; return this; }
        public Builder district(String v) { districtCode = v; return this; }
        public Builder record(String type, Object id) { recordType = type; recordId = String.valueOf(id); return this; }
        public Builder change(String before, String after) { oldValue = before; newValue = after; return this; }
        public Builder reason(String v) { reason = v; return this; }

        public AuditEvent build() {
            return new AuditEvent(entryId, occurredAt, action, outcome, actorId, actorLabel, actorRole, channel,
                    deviceId, ipAddress, latitude, longitude, districtCode, recordType, recordId, oldValue,
                    newValue, reason, correlationId);
        }
    }
}
