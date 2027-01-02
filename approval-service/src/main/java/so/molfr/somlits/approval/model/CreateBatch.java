package so.molfr.somlits.approval.model;

import java.util.List;

public class CreateBatch {
    private List<NewApproval> requests;

    public CreateBatch() {
    }

    public CreateBatch(List<NewApproval> requests) {
        this.requests = requests;
    }

    public List<NewApproval> getRequests() {
        return requests;
    }

    public void setRequests(List<NewApproval> requests) {
        this.requests = requests;
    }
}
