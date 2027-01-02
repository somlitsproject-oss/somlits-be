package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class HistoryEntry {
    private Instant at;
    private String event;
    private UUID actorId;
    private String detail;

    public HistoryEntry() {
    }

    public HistoryEntry(Instant at, String event, UUID actorId, String detail) {
        this.at = at;
        this.event = event;
        this.actorId = actorId;
        this.detail = detail;
    }

    public Instant getAt() {
        return at;
    }

    public void setAt(Instant at) {
        this.at = at;
    }

    public String getEvent() {
        return event;
    }

    public void setEvent(String event) {
        this.event = event;
    }

    public UUID getActorId() {
        return actorId;
    }

    public void setActorId(UUID actorId) {
        this.actorId = actorId;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }
}
