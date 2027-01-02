package so.molfr.somlits.auth.model;

import java.util.UUID;

public class AccountResponse {
    private final UUID accountId;

    public AccountResponse(UUID accountId) {
        this.accountId = accountId;
    }

    public UUID getAccountId() {
        return accountId;
    }
}
