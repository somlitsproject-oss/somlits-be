package so.molfr.somlits.approval.model;

import java.util.UUID;

public class CreateResult {
    private String requestKey;
    private UUID requestId;
    private String status;
    private String code;
    private String message;

    public CreateResult() {
    }

    public CreateResult(String requestKey, UUID requestId, String status, String code, String message) {
        this.requestKey = requestKey;
        this.requestId = requestId;
        this.status = status;
        this.code = code;
        this.message = message;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
