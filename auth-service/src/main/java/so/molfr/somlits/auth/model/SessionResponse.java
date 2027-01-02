package so.molfr.somlits.auth.model;

/** What the app receives after signing in. */
public class SessionResponse {
    private final String accessToken;
    private final long expiresIn;
    private final String refreshToken;

    public SessionResponse(String accessToken, long expiresIn, String refreshToken) {
        this.accessToken = accessToken;
        this.expiresIn = expiresIn;
        this.refreshToken = refreshToken;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public String getRefreshToken() {
        return refreshToken;
    }
}
