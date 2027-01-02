package so.molfr.somlits.auth.model;

import java.util.List;

public class BulkResponse {
    private final List<BulkRowResult> rows;

    public BulkResponse(List<BulkRowResult> rows) {
        this.rows = rows;
    }

    public List<BulkRowResult> getRows() {
        return rows;
    }
}
