package so.molfr.somlits.auth.model;

import java.util.UUID;

public class StaffRequestResponse {
    private UUID requestId;
    private String status;

    public StaffRequestResponse() {
    }

    public StaffRequestResponse(UUID requestId, String status) {
        this.requestId = requestId;
        this.status = status;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
