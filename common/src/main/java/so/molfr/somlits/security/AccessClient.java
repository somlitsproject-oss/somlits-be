package so.molfr.somlits.security;

public interface AccessClient {
    Access accessOf(String issuer, String subject);

    /** For a token tied to a sign-in session, so that ending the session stops the token. */
    default Access accessOf(String issuer, String subject, String sessionId) {
        return accessOf(issuer, subject);
    }
}
