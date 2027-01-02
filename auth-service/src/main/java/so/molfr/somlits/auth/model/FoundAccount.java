package so.molfr.somlits.auth.model;

import java.util.UUID;

public class FoundAccount {
    private final UUID accountId;
    private final boolean created;

    public FoundAccount(UUID accountId, boolean created) {
        this.accountId = accountId;
        this.created = created;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public boolean isCreated() {
        return created;
    }
}
