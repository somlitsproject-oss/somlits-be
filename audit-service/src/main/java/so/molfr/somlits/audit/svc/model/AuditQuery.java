package so.molfr.somlits.audit.svc.model;

import java.time.LocalDate;
import java.util.UUID;

/** What the caller is searching for; every part is optional. */
public class AuditQuery {
    private final LocalDate from;
    private final LocalDate to;
    private final String recordType;
    private final String recordId;
    private final UUID actorId;
    private final String action;
    private final String district;
    private final String cursor;
    private final Integer limit;

    public AuditQuery(LocalDate from,
            LocalDate to,
            String recordType,
            String recordId,
            UUID actorId,
            String action,
            String district,
            String cursor,
            Integer limit) {
        this.from = from;
        this.to = to;
        this.recordType = recordType;
        this.recordId = recordId;
        this.actorId = actorId;
        this.action = action;
        this.district = district;
        this.cursor = cursor;
        this.limit = limit;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public String getRecordType() {
        return recordType;
    }

    public String getRecordId() {
        return recordId;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getAction() {
        return action;
    }

    public String getDistrict() {
        return district;
    }

    public String getCursor() {
        return cursor;
    }

    public Integer getLimit() {
        return limit;
    }
}
