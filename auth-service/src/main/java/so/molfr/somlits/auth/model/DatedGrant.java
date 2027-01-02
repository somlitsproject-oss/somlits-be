package so.molfr.somlits.auth.model;

import java.time.Instant;
import so.molfr.somlits.security.Grant;

/** A role and when it stops. */
public class DatedGrant {
    private final Grant grant;
    private final Instant validTo;

    public DatedGrant(Grant grant, Instant validTo) {
        this.grant = grant;
        this.validTo = validTo;
    }

    public Grant getGrant() {
        return grant;
    }

    public Instant getValidTo() {
        return validTo;
    }
}
