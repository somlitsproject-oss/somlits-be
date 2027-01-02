package so.molfr.somlits.sync.model;

public class DeviceCheck {
    private String number;
    private String status;
    private boolean allowed;

    public DeviceCheck() {
    }

    public DeviceCheck(String number, String status, boolean allowed) {
        this.number = number;
        this.status = status;
        this.allowed = allowed;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isAllowed() {
        return allowed;
    }

    public void setAllowed(boolean allowed) {
        this.allowed = allowed;
    }
}
