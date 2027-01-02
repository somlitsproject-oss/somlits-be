package so.molfr.somlits.approval.model;

public class OutboxMessage {
    private long id;
    private String ownerService;
    private String body;
    private int attempts;

    public OutboxMessage() {
    }

    public OutboxMessage(long id, String ownerService, String body, int attempts) {
        this.id = id;
        this.ownerService = ownerService;
        this.body = body;
        this.attempts = attempts;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getOwnerService() {
        return ownerService;
    }

    public void setOwnerService(String ownerService) {
        this.ownerService = ownerService;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }
}
