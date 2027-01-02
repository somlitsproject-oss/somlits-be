package so.molfr.somlits.auth.model;

import java.util.UUID;

public class StaffRequestRecord {
    private UUID requestId;
    private UUID approvalId;
    private UUID requestedBy;
    private String status;
    private int round;
    private String details;
    private UUID accountId;
    private String reason;

    public StaffRequestRecord() {
    }

    public StaffRequestRecord(UUID requestId, UUID approvalId, UUID requestedBy, String status, int round, String details, UUID accountId, String reason) {
        this.requestId = requestId;
        this.approvalId = approvalId;
        this.requestedBy = requestedBy;
        this.status = status;
        this.round = round;
        this.details = details;
        this.accountId = accountId;
        this.reason = reason;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public UUID getApprovalId() {
        return approvalId;
    }

    public void setApprovalId(UUID approvalId) {
        this.approvalId = approvalId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(UUID requestedBy) {
        this.requestedBy = requestedBy;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
