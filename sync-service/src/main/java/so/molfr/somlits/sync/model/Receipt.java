package so.molfr.somlits.sync.model;

public class Receipt {
    private String syncId;
    private String status;
    private String code;

    public Receipt() {
    }

    public Receipt(String syncId, String status, String code) {
        this.syncId = syncId;
        this.status = status;
        this.code = code;
    }

    public String getSyncId() {
        return syncId;
    }

    public void setSyncId(String syncId) {
        this.syncId = syncId;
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
