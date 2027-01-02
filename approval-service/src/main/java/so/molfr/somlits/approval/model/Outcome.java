package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

/** What the owning service is told. */
public class Outcome {
    private UUID requestId;
    private String typeCode;
    private String subjectType;
    private String subjectId;
    private int round;
    private String choice;
    private String result;
    private String reason;
    private UUID decidedBy;
    private Instant decidedAt;

    public Outcome() {
    }

    public Outcome(UUID requestId, String typeCode, String subjectType, String subjectId, int round, String choice, String result, String reason, UUID decidedBy, Instant decidedAt) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.round = round;
        this.choice = choice;
        this.result = result;
        this.reason = reason;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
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

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }

    public String getChoice() {
        return choice;
    }

    public void setChoice(String choice) {
        this.choice = choice;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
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

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }
}
