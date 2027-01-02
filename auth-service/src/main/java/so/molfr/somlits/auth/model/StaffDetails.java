package so.molfr.somlits.auth.model;

import java.util.List;
import java.util.UUID;

public class StaffDetails {
    private final UUID accountId;
    private final String kind;
    private final String status;
    private final String staffNumber;
    private final String fullName;
    private final String nationalId;
    private final String phone;
    private final String office;
    private final String job;
    private final List<StaffRole> roles;

    public StaffDetails(UUID accountId,
            String kind,
            String status,
            String staffNumber,
            String fullName,
            String nationalId,
            String phone,
            String office,
            String job,
            List<StaffRole> roles) {
        this.accountId = accountId;
        this.kind = kind;
        this.status = status;
        this.staffNumber = staffNumber;
        this.fullName = fullName;
        this.nationalId = nationalId;
        this.phone = phone;
        this.office = office;
        this.job = job;
        this.roles = roles;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getKind() {
        return kind;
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

    public String getNationalId() {
        return nationalId;
    }

    public String getPhone() {
        return phone;
    }

    public String getOffice() {
        return office;
    }

    public String getJob() {
        return job;
    }

    public List<StaffRole> getRoles() {
        return roles;
    }

    /** A copy for readers who may not see the national ID. */
    public StaffDetails withoutNationalId() {
        return new StaffDetails(accountId, kind, status, staffNumber, fullName, null, phone, office, job, roles);
    }
}
