package so.molfr.somlits.audit.svc.model;

import java.util.List;

/** One page of results; nextCursor is null on the last page. */
public class AuditPage {
    private final List<AuditEntry> items;
    private final String nextCursor;

    public AuditPage(List<AuditEntry> items, String nextCursor) {
        this.items = items;
        this.nextCursor = nextCursor;
    }

    public List<AuditEntry> getItems() {
        return items;
    }

    public String getNextCursor() {
        return nextCursor;
    }
}
