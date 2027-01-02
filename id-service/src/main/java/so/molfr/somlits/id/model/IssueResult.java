package so.molfr.somlits.id.model;

public class IssueResult {
    private final String value;
    private final boolean created;   // false when an earlier number was returned again

    public IssueResult(String value, boolean created) {
        this.value = value;
        this.created = created;
    }

    public String getValue() {
        return value;
    }

    public boolean isCreated() {
        return created;
    }
}
