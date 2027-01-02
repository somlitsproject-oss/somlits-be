package so.molfr.somlits.settings.model;

/** Open or close an office or area. */
public class ActiveRequest {
    private Boolean active;
    private String reason;

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
