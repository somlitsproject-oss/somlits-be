package so.molfr.somlits.auth.model;

/** Body of POST /v1/auth/pin. */
public class PinRequest {
    private String ticket;
    private String pin;

    public String getTicket() {
        return ticket;
    }

    public void setTicket(String ticket) {
        this.ticket = ticket;
    }

    public String getPin() {
        return pin;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }
}
