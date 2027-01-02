package so.molfr.somlits.auth.model;

import java.util.UUID;

public class ApprovalOutcome {
    private UUID requestId;
    private String subjectId;
    private int round;
    private String result;
    private String reason;
    private UUID decidedBy;

    public ApprovalOutcome() {
    }

    public ApprovalOutcome(String subjectId, int round, String result, String reason, UUID decidedBy) {
        this.subjectId = subjectId;
        this.round = round;
        this.result = result;
        this.reason = reason;
        this.decidedBy = decidedBy;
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

    /** The approval service's id for the request. */
    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }
}
