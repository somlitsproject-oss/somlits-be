package so.molfr.somlits.auth.model;

import java.util.List;

/** One page of the staff list; next is null on the last page. */
public class UserPageResponse {
    private final List<StaffSummary> items;
    private final String next;

    public UserPageResponse(List<StaffSummary> items, String next) {
        this.items = items;
        this.next = next;
    }

    public List<StaffSummary> getItems() {
        return items;
    }

    public String getNext() {
        return next;
    }
}
