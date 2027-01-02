package so.molfr.somlits.approval.model;

import java.util.UUID;

public class DecisionResult {
    private UUID requestId;
    private String status;
    private String choice;
    private int round;
    private String code;
    private String message;

    public DecisionResult() {
    }

    public DecisionResult(UUID requestId, String status, String choice, int round, String code, String message) {
        this.requestId = requestId;
        this.status = status;
        this.choice = choice;
        this.round = round;
        this.code = code;
        this.message = message;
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

    public String getChoice() {
        return choice;
    }

    public void setChoice(String choice) {
        this.choice = choice;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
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
