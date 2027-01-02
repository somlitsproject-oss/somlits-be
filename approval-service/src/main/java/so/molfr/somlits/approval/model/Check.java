package so.molfr.somlits.approval.model;

/** One automatic check, run by the service that raised the request. */
public class Check {
    private String rule;
    private boolean passed;
    private Boolean mandatory;
    private String detail;

    public Check() {
    }

    public Check(String rule, boolean passed, Boolean mandatory, String detail) {
        this.rule = rule;
        this.passed = passed;
        this.mandatory = mandatory;
        this.detail = detail;
    }

    public String getRule() {
        return rule;
    }

    public void setRule(String rule) {
        this.rule = rule;
    }

    public boolean isPassed() {
        return passed;
    }

    public void setPassed(boolean passed) {
        this.passed = passed;
    }

    public Boolean getMandatory() {
        return mandatory;
    }

    public void setMandatory(Boolean mandatory) {
        this.mandatory = mandatory;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }
}
