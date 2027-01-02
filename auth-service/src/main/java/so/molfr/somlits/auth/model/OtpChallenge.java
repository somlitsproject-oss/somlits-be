package so.molfr.somlits.auth.model;

import java.util.UUID;

/** A code waiting to be verified. */
public class OtpChallenge {
    private final UUID id;
    private final String codeHash;

    public OtpChallenge(UUID id, String codeHash) {
        this.id = id;
        this.codeHash = codeHash;
    }

    public UUID getId() {
        return id;
    }

    public String getCodeHash() {
        return codeHash;
    }
}
