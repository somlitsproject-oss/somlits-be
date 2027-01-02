package so.molfr.somlits.approval.model;

import java.util.List;

public class ResubmitRequest {
    private List<Check> checks;

    public ResubmitRequest() {
    }

    public ResubmitRequest(List<Check> checks) {
        this.checks = checks;
    }

    public List<Check> getChecks() {
        return checks;
    }

    public void setChecks(List<Check> checks) {
        this.checks = checks;
    }
}
