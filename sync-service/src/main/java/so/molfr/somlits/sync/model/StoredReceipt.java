package so.molfr.somlits.sync.model;

public class StoredReceipt {
    private String contentHash;
    private String status;
    private String code;

    public StoredReceipt() {
    }

    public StoredReceipt(String contentHash, String status, String code) {
        this.contentHash = contentHash;
        this.status = status;
        this.code = code;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
