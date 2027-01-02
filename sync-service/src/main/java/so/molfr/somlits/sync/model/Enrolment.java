package so.molfr.somlits.sync.model;

public class Enrolment {
    private String status;
    private String enrolmentCode;

    public Enrolment() {
    }

    public Enrolment(String status, String enrolmentCode) {
        this.status = status;
        this.enrolmentCode = enrolmentCode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getEnrolmentCode() {
        return enrolmentCode;
    }

    public void setEnrolmentCode(String enrolmentCode) {
        this.enrolmentCode = enrolmentCode;
    }
}
