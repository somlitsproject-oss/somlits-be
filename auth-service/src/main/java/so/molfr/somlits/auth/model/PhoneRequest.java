package so.molfr.somlits.auth.model;

/** Body of POST /v1/auth/otp. */
public class PhoneRequest {
    private String phone;

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }
}
