package so.molfr.somlits.auth.model;

import java.util.List;

/** A staff member that has been checked and may be saved. */
public class NewStaff {
    private final String fullName;
    private final String nationalId;
    private final String phone;
    private final String office;
    private final String job;
    private final String issuer;
    private final String subject;
    private final List<NewRole> roles;

    public NewStaff(String fullName,
            String nationalId,
            String phone,
            String office,
            String job,
            String issuer,
            String subject,
            List<NewRole> roles) {
        this.fullName = fullName;
        this.nationalId = nationalId;
        this.phone = phone;
        this.office = office;
        this.job = job;
        this.issuer = issuer;
        this.subject = subject;
        this.roles = roles;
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

    public String getIssuer() {
        return issuer;
    }

    public String getSubject() {
        return subject;
    }

    public List<NewRole> getRoles() {
        return roles;
    }
}
