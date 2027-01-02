package so.molfr.somlits.auth.model;

/** Kind and status of one account. */
public class AccountStatus {
    private final String kind;
    private final String status;

    public AccountStatus(String kind, String status) {
        this.kind = kind;
        this.status = status;
    }

    public String getKind() {
        return kind;
    }

    public String getStatus() {
        return status;
    }
}
