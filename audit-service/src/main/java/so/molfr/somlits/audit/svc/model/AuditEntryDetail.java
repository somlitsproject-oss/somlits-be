package so.molfr.somlits.audit.svc.model;

/** One entry with everything recorded about it. */
public class AuditEntryDetail {
    private final AuditEntry entry;
    private final String ipAddress;
    private final String oldValue;
    private final String newValue;
    private final String reason;
    private final String correlationId;
    private final Long chainNo;

    public AuditEntryDetail(AuditEntry entry,
            String ipAddress,
            String oldValue,
            String newValue,
            String reason,
            String correlationId,
            Long chainNo) {
        this.entry = entry;
        this.ipAddress = ipAddress;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.reason = reason;
        this.correlationId = correlationId;
        this.chainNo = chainNo;
    }

    public AuditEntry getEntry() {
        return entry;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public String getReason() {
        return reason;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Long getChainNo() {
        return chainNo;
    }
}
