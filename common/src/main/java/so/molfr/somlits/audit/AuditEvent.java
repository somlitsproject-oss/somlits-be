
package so.molfr.somlits.audit;

import java.time.Instant;
import java.util.UUID;
/**
 * Stores details about an action performed by a user or system.
 * Contains actor, action, time, device, location and record details.
 * Sensitive personal information must not be stored in oldValue or newValue.
 */
public record AuditEvent(
        UUID entryId, Instant occurredAt, String action, Outcome outcome,
        UUID actorId, String actorLabel, String actorRole, String channel,
        String deviceId, String ipAddress, Double latitude, Double longitude,
        String districtCode, String recordType, String recordId, String oldValue,
        String newValue, String reason, String correlationId
) {

    public enum Outcome {
        SUCCESS,
        DENIED,
        FAILED
    }

    public static Builder of(String action) {
        return new Builder(action);
    }

    public static final class Builder {

        private UUID entryId;
        private Instant occurredAt;
        private final String action;
        private Outcome outcome = Outcome.SUCCESS;

        private UUID actorId;
        private String actorLabel;
        private String actorRole;
        private String channel;
        private String deviceId;
        private String ipAddress;

        private Double latitude;
        private Double longitude;
        private String districtCode;

        private String recordType;
        private String recordId;
        private String oldValue;
        private String newValue;
        private String reason;
        private String correlationId;

        private Builder(String action) {
            this.action = action;
        }

        public Builder entryId(UUID value) {
            this.entryId = value;
            return this;
        }

        public Builder occurredAt(Instant value) {
            this.occurredAt = value;
            return this;
        }

        public Builder outcome(Outcome value) {
            this.outcome = value;
            return this;
        }

        public Builder actor(UUID id, String label) {
            this.actorId = id;
            this.actorLabel = label;
            return this;
        }

        public Builder actorRole(String value) {
            this.actorRole = value;
            return this;
        }

        public Builder device(String channel, String deviceId) {
            this.channel = channel;
            this.deviceId = deviceId;
            return this;
        }

        public Builder ipAddress(String value) {
            this.ipAddress = value;
            return this;
        }

        public Builder gps(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
            return this;
        }

        public Builder district(String value) {
            this.districtCode = value;
            return this;
        }

        public Builder record(String type, Object id) {
            if (type == null || type.isBlank() || id == null) {
                throw new IllegalArgumentException(
                        "Record type and ID are required"
                );
            }

            this.recordType = type;
            this.recordId = id.toString();
            return this;
        }

        public Builder change(String before, String after) {
            this.oldValue = before;
            this.newValue = after;
            return this;
        }

        public Builder reason(String value) {
            this.reason = value;
            return this;
        }

        public Builder correlationId(String value) {
            this.correlationId = value;
            return this;
        }

        public AuditEvent build() {

            if (action == null || action.isBlank()) {
                throw new IllegalArgumentException(
                        "Audit action is required"
                );
            }

            if (outcome == null) {
                throw new IllegalArgumentException(
                        "Audit outcome is required"
                );
            }

            if ((latitude == null) != (longitude == null)) {
                throw new IllegalArgumentException(
                        "Latitude and longitude must be provided together"
                );
            }

            if (latitude != null &&
                    (!Double.isFinite(latitude) ||
                            !Double.isFinite(longitude) ||
                            latitude < -90 || latitude > 90 ||
                            longitude < -180 || longitude > 180)) {
                throw new IllegalArgumentException(
                        "Invalid GPS coordinates"
                );
            }

            if ((recordType == null) != (recordId == null)) {
                throw new IllegalArgumentException(
                        "Record type and ID must be provided together"
                );
            }

            return new AuditEvent(entryId, occurredAt, action, outcome, actorId, actorLabel,
                    actorRole, channel, deviceId, ipAddress, latitude, longitude, districtCode,
                    recordType, recordId, oldValue, newValue, reason, correlationId
            );
        }
    }
}
