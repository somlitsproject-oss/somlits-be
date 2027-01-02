package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class TaskItem {
    private UUID requestId;
    private String typeCode;
    private String tier;
    private String subjectType;
    private String subjectId;
    private Instant dueAt;
    private int round;
    private boolean canDecide;

    public TaskItem() {
    }

    public TaskItem(UUID requestId, String typeCode, String tier, String subjectType, String subjectId, Instant dueAt, int round, boolean canDecide) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.tier = tier;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.dueAt = dueAt;
        this.round = round;
        this.canDecide = canDecide;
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

    public boolean isCanDecide() {
        return canDecide;
    }

    public void setCanDecide(boolean canDecide) {
        this.canDecide = canDecide;
    }
}
