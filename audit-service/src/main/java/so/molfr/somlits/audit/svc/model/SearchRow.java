package so.molfr.somlits.audit.svc.model;

/** A result row together with its event number, which the cursor needs. */
public class SearchRow {
    private final AuditEntry entry;
    private final long eventNo;

    public SearchRow(AuditEntry entry, long eventNo) {
        this.entry = entry;
        this.eventNo = eventNo;
    }

    public AuditEntry getEntry() {
        return entry;
    }

    public long getEventNo() {
        return eventNo;
    }
}
