package so.molfr.somlits.security;

public interface AccessClient {
    Access accessOf(String issuer, String subject);
}
