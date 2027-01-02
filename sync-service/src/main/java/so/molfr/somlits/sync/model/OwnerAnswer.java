package so.molfr.somlits.sync.model;

public class OwnerAnswer {
    private String outcome;
    private String permanentNumber;
    private String code;
    private String reason;

    public OwnerAnswer() {
    }

    public OwnerAnswer(String outcome, String permanentNumber, String code, String reason) {
        this.outcome = outcome;
        this.permanentNumber = permanentNumber;
        this.code = code;
        this.reason = reason;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getPermanentNumber() {
        return permanentNumber;
    }

    public void setPermanentNumber(String permanentNumber) {
        this.permanentNumber = permanentNumber;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
