package so.molfr.somlits.auth.model;

/** Why an account is closed, suspended or restored. */
public class ReasonRequest {
    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
