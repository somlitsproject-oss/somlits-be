package so.molfr.somlits.sync.model;

public class KeyRequest {
    private String publicKey;

    public KeyRequest() {
    }

    public KeyRequest(String publicKey) {
        this.publicKey = publicKey;
    }

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }
}
