package so.molfr.somlits.sync.model;

public class KeyResult {
    private String status;
    private String batchKey;

    public KeyResult() {
    }

    public KeyResult(String status, String batchKey) {
        this.status = status;
        this.batchKey = batchKey;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getBatchKey() {
        return batchKey;
    }

    public void setBatchKey(String batchKey) {
        this.batchKey = batchKey;
    }
}
