package so.molfr.somlits.auth.model;

import java.util.UUID;

public class StaffSummary {
    private final UUID accountId;
    private final String status;
    private final String staffNumber;
    private final String fullName;
    private final String office;
    private final String job;

    public StaffSummary(UUID accountId,
            String status,
            String staffNumber,
            String fullName,
            String office,
            String job) {
        this.accountId = accountId;
        this.status = status;
        this.staffNumber = staffNumber;
        this.fullName = fullName;
        this.office = office;
        this.job = job;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getStatus() {
        return status;
    }

    public String getStaffNumber() {
        return staffNumber;
    }

    public String getFullName() {
        return fullName;
    }

    public String getOffice() {
        return office;
    }

    public String getJob() {
        return job;
    }
}
