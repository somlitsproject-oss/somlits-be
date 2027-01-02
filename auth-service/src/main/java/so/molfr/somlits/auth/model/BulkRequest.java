package so.molfr.somlits.auth.model;

import java.util.List;

/** Many staff at once. With checkOnly nothing is saved. */
public class BulkRequest {
    private Boolean checkOnly;
    private List<StaffRequest> users;

    public Boolean getCheckOnly() {
        return checkOnly;
    }

    public void setCheckOnly(Boolean checkOnly) {
        this.checkOnly = checkOnly;
    }

    public List<StaffRequest> getUsers() {
        return users;
    }

    public void setUsers(List<StaffRequest> users) {
        this.users = users;
    }
}
