package so.molfr.somlits.auth.model;

import java.util.UUID;

/** What sign-in needs to know about an account. */
public class PinAccount {
    private final UUID id;
    private final String pinHash;
    private final String status;

    public PinAccount(UUID id, String pinHash, String status) {
        this.id = id;
        this.pinHash = pinHash;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public String getPinHash() {
        return pinHash;
    }

    public String getStatus() {
        return status;
    }
}
