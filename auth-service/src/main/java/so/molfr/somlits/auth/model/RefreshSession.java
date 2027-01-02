package so.molfr.somlits.auth.model;

import java.time.Instant;
import java.util.UUID;

/** The session a refresh token belongs to. */
public class RefreshSession {
    private final UUID accountId;
    private final UUID sessionId;
    private final Instant startedAt;

    public RefreshSession(UUID accountId, UUID sessionId, Instant startedAt) {
        this.accountId = accountId;
        this.sessionId = sessionId;
        this.startedAt = startedAt;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }
}
