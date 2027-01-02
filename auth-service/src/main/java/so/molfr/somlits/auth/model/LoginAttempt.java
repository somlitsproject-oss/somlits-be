package so.molfr.somlits.auth.model;

import java.time.Instant;

/** Wrong-PIN counter of one phone. */
public class LoginAttempt {
    private final int count;
    private final Instant lockedUntil;
    private final int locks;

    public LoginAttempt(int count, Instant lockedUntil, int locks) {
        this.count = count;
        this.lockedUntil = lockedUntil;
        this.locks = locks;
    }

    public int getCount() {
        return count;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public int getLocks() {
        return locks;
    }
}
