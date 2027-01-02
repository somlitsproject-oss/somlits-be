package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class TaskRow {
    private UUID requestId;
    private String typeCode;
    private String tier;
    private String subjectType;
    private String subjectId;
    private UUID requesterId;
    private String excluded;
    private Instant activeFrom;
    private Instant dueAt;
    private int round;

    public TaskRow() {
    }

    public TaskRow(UUID requestId, String typeCode, String tier, String subjectType, String subjectId, UUID requesterId, String excluded, Instant activeFrom, Instant dueAt, int round) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.tier = tier;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.requesterId = requesterId;
        this.excluded = excluded;
        this.activeFrom = activeFrom;
        this.dueAt = dueAt;
        this.round = round;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        this.tier = tier;
    }

    public String getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(String subjectType) {
        this.subjectType = subjectType;
    }

    public String getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(String subjectId) {
        this.subjectId = subjectId;
    }

    public UUID getRequesterId() {
        return requesterId;
    }

    public void setRequesterId(UUID requesterId) {
        this.requesterId = requesterId;
    }

    public String getExcluded() {
        return excluded;
    }

    public void setExcluded(String excluded) {
        this.excluded = excluded;
    }

    public Instant getActiveFrom() {
        return activeFrom;
    }

    public void setActiveFrom(Instant activeFrom) {
        this.activeFrom = activeFrom;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }
}
