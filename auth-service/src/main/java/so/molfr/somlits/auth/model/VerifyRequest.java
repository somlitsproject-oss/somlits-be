package so.molfr.somlits.auth.model;

/** Body of POST /v1/auth/otp/verify. */
public class VerifyRequest {
    private String phone;
    private String code;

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
}
