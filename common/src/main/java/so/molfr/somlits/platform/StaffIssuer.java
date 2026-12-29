package so.molfr.somlits.platform;

import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Where staff tokens come from (Entra ID). The decoder must check signature, issuer, audience and expiry. */
public record StaffIssuer(String issuer, JwtDecoder decoder) {}
