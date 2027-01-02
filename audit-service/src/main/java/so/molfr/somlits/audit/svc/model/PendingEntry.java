package so.molfr.somlits.audit.svc.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An entry waiting to be sealed. entryId is null when it must not be sealed. */
public class PendingEntry {
    private final long eventNo;
    private final UUID entryId;
    private final Instant occurredAt;
    private final List<String> fields;

    public PendingEntry(long eventNo, UUID entryId, Instant occurredAt, List<String> fields) {
        this.eventNo = eventNo;
        this.entryId = entryId;
        this.occurredAt = occurredAt;
        this.fields = fields;
    }

    public long getEventNo() {
        return eventNo;
    }

    public UUID getEntryId() {
        return entryId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public List<String> getFields() {
        return fields;
    }
}
