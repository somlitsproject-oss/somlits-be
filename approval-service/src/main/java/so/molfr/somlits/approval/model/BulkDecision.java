package so.molfr.somlits.approval.model;

import java.util.UUID;

public class BulkDecision {
    private UUID requestId;
    private String choice;
    private String reason;
    private String note;
    private String overrideReason;

    public BulkDecision() {
    }

    public BulkDecision(UUID requestId, String choice, String reason, String note, String overrideReason) {
        this.requestId = requestId;
        this.choice = choice;
        this.reason = reason;
        this.note = note;
        this.overrideReason = overrideReason;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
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

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getOverrideReason() {
        return overrideReason;
    }

    public void setOverrideReason(String overrideReason) {
        this.overrideReason = overrideReason;
    }
}
