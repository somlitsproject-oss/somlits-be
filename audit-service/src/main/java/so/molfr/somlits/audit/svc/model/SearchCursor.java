package so.molfr.somlits.audit.svc.model;

import java.sql.Timestamp;

/** Where the next page starts. */
public class SearchCursor {
    private final Timestamp occurredAt;
    private final long eventNo;

    public SearchCursor(Timestamp occurredAt, long eventNo) {
        this.occurredAt = occurredAt;
        this.eventNo = eventNo;
    }

    public Timestamp getOccurredAt() {
        return occurredAt;
    }

    public long getEventNo() {
        return eventNo;
    }
}
