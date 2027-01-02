package so.molfr.somlits.approval.model;

import java.util.UUID;

public class Reassignment {
    private UUID accountId;
    private String roleCode;
    private String reason;

    public Reassignment() {
    }

    public Reassignment(UUID accountId, String roleCode, String reason) {
        this.accountId = accountId;
        this.roleCode = roleCode;
        this.reason = reason;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
