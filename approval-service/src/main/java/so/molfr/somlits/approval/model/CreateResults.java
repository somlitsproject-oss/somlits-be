package so.molfr.somlits.approval.model;

import java.util.List;

public class CreateResults {
    private List<CreateResult> results;

    public CreateResults() {
    }

    public CreateResults(List<CreateResult> results) {
        this.results = results;
    }

    public List<CreateResult> getResults() {
        return results;
    }

    public void setResults(List<CreateResult> results) {
        this.results = results;
    }
}
