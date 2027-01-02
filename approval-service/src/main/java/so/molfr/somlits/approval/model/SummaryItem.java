package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class SummaryItem {
    private UUID requestId;
    private String typeCode;
    private String subjectType;
    private String subjectId;
    private String status;
    private Instant createdAt;
    private Instant dueAt;

    public SummaryItem() {
    }

    public SummaryItem(UUID requestId, String typeCode, String subjectType, String subjectId, String status, Instant createdAt, Instant dueAt) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.status = status;
        this.createdAt = createdAt;
        this.dueAt = dueAt;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }
}
