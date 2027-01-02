package so.molfr.somlits.auth.model;

import java.util.UUID;

public class StaffRequestView {
    private UUID requestId;
    private String status;
    private String reason;
    private UUID accountId;
    private StaffRequest details;

    public StaffRequestView() {
    }

    public StaffRequestView(UUID requestId, String status, String reason, UUID accountId, StaffRequest details) {
        this.requestId = requestId;
        this.status = status;
        this.reason = reason;
        this.accountId = accountId;
        this.details = details;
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

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public StaffRequest getDetails() {
        return details;
    }

    public void setDetails(StaffRequest details) {
        this.details = details;
    }
}
