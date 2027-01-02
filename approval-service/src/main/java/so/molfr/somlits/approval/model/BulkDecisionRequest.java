package so.molfr.somlits.approval.model;

import java.util.List;

public class BulkDecisionRequest {
    private List<BulkDecision> decisions;

    public BulkDecisionRequest() {
    }

    public BulkDecisionRequest(List<BulkDecision> decisions) {
        this.decisions = decisions;
    }

    public List<BulkDecision> getDecisions() {
        return decisions;
    }

    public void setDecisions(List<BulkDecision> decisions) {
        this.decisions = decisions;
    }
}
