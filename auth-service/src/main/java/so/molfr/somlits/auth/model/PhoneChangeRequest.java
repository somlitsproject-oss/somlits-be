package so.molfr.somlits.auth.model;

/** The signed-in user changes their own phone. */
public class PhoneChangeRequest {
    private String phone;
    private String code;
    private String pin;

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getPin() {
        return pin;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }
}
