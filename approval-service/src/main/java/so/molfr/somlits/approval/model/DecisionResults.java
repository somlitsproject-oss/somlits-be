package so.molfr.somlits.approval.model;

import java.util.List;

public class DecisionResults {
    private List<DecisionResult> results;

    public DecisionResults() {
    }

    public DecisionResults(List<DecisionResult> results) {
        this.results = results;
    }

    public List<DecisionResult> getResults() {
        return results;
    }

    public void setResults(List<DecisionResult> results) {
        this.results = results;
    }
}
