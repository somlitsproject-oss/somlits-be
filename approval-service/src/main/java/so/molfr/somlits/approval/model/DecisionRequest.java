package so.molfr.somlits.approval.model;

public class DecisionRequest {
    private String choice;
    private String reason;
    private String note;
    private String overrideReason;

    public DecisionRequest() {
    }

    public DecisionRequest(String choice, String reason, String note, String overrideReason) {
        this.choice = choice;
        this.reason = reason;
        this.note = note;
        this.overrideReason = overrideReason;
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
