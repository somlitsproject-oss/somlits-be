package so.molfr.somlits.auth.model;

import java.time.Instant;
import java.util.UUID;

/** What an access check needs to know about an account. */
public class AccessAccount {
    private final UUID id;
    private final String status;
    private final Instant validUntil;

    public AccessAccount(UUID id, String status, Instant validUntil) {
        this.id = id;
        this.status = status;
        this.validUntil = validUntil;
    }

    public UUID getId() {
        return id;
    }

    public String getStatus() {
        return status;
    }

    public Instant getValidUntil() {
        return validUntil;
    }
}
