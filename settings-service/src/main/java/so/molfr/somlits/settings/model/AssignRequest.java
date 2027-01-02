package so.molfr.somlits.settings.model;

import java.util.UUID;

/** The office that serves a district. */
public class AssignRequest {
    private UUID officeId;
    private String reason;

    public UUID getOfficeId() {
        return officeId;
    }

    public void setOfficeId(UUID officeId) {
        this.officeId = officeId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
