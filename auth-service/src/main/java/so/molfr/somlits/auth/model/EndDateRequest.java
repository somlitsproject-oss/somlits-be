package so.molfr.somlits.auth.model;

import java.time.Instant;

/** When a keeper account stops; empty means no end. */
public class EndDateRequest {
    private Instant validUntil;

    public Instant getValidUntil() {
        return validUntil;
    }

    public void setValidUntil(Instant validUntil) {
        this.validUntil = validUntil;
    }
}
