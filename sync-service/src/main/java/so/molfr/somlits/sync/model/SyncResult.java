package so.molfr.somlits.sync.model;

import java.util.UUID;

public class SyncResult {
    private UUID syncId;
    private String status;
    private String code;
    private String reason;
    private String tempNumber;
    private String permanentNumber;
    private String flags;
    private long seq;

    public SyncResult() {
    }

    public SyncResult(UUID syncId, String status, String code, String reason, String tempNumber, String permanentNumber, String flags, long seq) {
        this.syncId = syncId;
        this.status = status;
        this.code = code;
        this.reason = reason;
        this.tempNumber = tempNumber;
        this.permanentNumber = permanentNumber;
        this.flags = flags;
        this.seq = seq;
    }

    public UUID getSyncId() {
        return syncId;
    }

    public void setSyncId(UUID syncId) {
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

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getTempNumber() {
        return tempNumber;
    }

    public void setTempNumber(String tempNumber) {
        this.tempNumber = tempNumber;
    }

    public String getPermanentNumber() {
        return permanentNumber;
    }

    public void setPermanentNumber(String permanentNumber) {
        this.permanentNumber = permanentNumber;
    }

    public String getFlags() {
        return flags;
    }

    public void setFlags(String flags) {
        this.flags = flags;
    }

    public long getSeq() {
        return seq;
    }

    public void setSeq(long seq) {
        this.seq = seq;
    }
}
