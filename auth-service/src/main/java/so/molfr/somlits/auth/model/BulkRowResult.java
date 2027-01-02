package so.molfr.somlits.auth.model;

import java.util.UUID;

/** What happened to one row of a bulk upload. */
public class BulkRowResult {
    private final int row;
    private final UUID accountId;
    private final String staffNumber;
    private final String error;
    private final String message;

    public BulkRowResult(int row, UUID accountId, String staffNumber, String error, String message) {
        this.row = row;
        this.accountId = accountId;
        this.staffNumber = staffNumber;
        this.error = error;
        this.message = message;
    }

    public int getRow() {
        return row;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getStaffNumber() {
        return staffNumber;
    }

    public String getError() {
        return error;
    }

    public String getMessage() {
        return message;
    }
}
