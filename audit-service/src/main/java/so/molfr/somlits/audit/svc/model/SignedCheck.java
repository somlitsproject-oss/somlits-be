package so.molfr.somlits.audit.svc.model;

/** A stored check result and its signature. */
public class SignedCheck {
    private final ChainCheck check;
    private final byte[] mac;

    public SignedCheck(ChainCheck check, byte[] mac) {
        this.check = check;
        this.mac = mac;
    }

    public ChainCheck getCheck() {
        return check;
    }

    public byte[] getMac() {
        return mac;
    }
}
