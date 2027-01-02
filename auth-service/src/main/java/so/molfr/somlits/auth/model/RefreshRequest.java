package so.molfr.somlits.auth.model;

/** Body of POST /v1/auth/refresh. */
public class RefreshRequest {
    private String refreshToken;

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }
}
