package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

public class StatusView {
    private UUID requestId;
    private String typeCode;
    private String status;
    private int round;
    private Instant dueAt;
    private Instant decidedAt;
    private String choice;
    private String reason;
    private UUID decidedBy;
    private String subjectId;

    public StatusView() {
    }

    public StatusView(UUID requestId, String typeCode, String status, int round, Instant dueAt, Instant decidedAt, String choice, String reason,
                      UUID decidedBy, String subjectId) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.status = status;
        this.round = round;
        this.dueAt = dueAt;
        this.decidedAt = decidedAt;
        this.choice = choice;
        this.reason = reason;
        this.decidedBy = decidedBy;
        this.subjectId = subjectId;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getChoice() {
        return choice;
    }

    public void setChoice(String choice) {
        this.choice = choice;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(UUID decidedBy) {
        this.decidedBy = decidedBy;
    }

    public String getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(String subjectId) {
        this.subjectId = subjectId;
    }
}
