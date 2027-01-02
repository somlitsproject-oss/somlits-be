package so.molfr.somlits.auth.model;

import java.util.UUID;

public class CreatedStaffResponse {
    private final UUID accountId;
    private final String staffNumber;

    public CreatedStaffResponse(UUID accountId, String staffNumber) {
        this.accountId = accountId;
        this.staffNumber = staffNumber;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getStaffNumber() {
        return staffNumber;
    }
}
