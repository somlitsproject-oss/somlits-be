package so.molfr.somlits.settings.model;

import java.time.Instant;
import java.util.UUID;

public class SettingHistory {
    private final String scopeLevel;
    private final String scopeCode;
    private final String value;
    private final int version;
    private final String reason;
    private final UUID changedBy;
    private final Instant validFrom;
    private final Instant validTo;

    public SettingHistory(String scopeLevel,
            String scopeCode,
            String value,
            int version,
            String reason,
            UUID changedBy,
            Instant validFrom,
            Instant validTo) {
        this.scopeLevel = scopeLevel;
        this.scopeCode = scopeCode;
        this.value = value;
        this.version = version;
        this.reason = reason;
        this.changedBy = changedBy;
        this.validFrom = validFrom;
        this.validTo = validTo;
    }

    public String getScopeLevel() {
        return scopeLevel;
    }

    public String getScopeCode() {
        return scopeCode;
    }

    public String getValue() {
        return value;
    }

    public int getVersion() {
        return version;
    }

    public String getReason() {
        return reason;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public Instant getValidTo() {
        return validTo;
    }
}
