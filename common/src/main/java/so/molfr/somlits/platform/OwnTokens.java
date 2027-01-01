package so.molfr.somlits.platform;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** How every service checks the tokens the auth service gives to owners and keepers. */
@Component
public class OwnTokens {
    public static final String ISSUER = "somlits";
    public static final String AUDIENCE = "somlits";

    // Only the auth service has the private key; every other service can check a token but not make one.
    private final RSAPublicKey key;
    private final Clock clock;

    OwnTokens(@Value("${somlits.auth.token-public-key}") String base64Key, Clock clock) {
        try {
            this.key = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64Key)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("somlits.auth.token-public-key must be a base64 RSA public key", e);
        }
        this.clock = clock;
    }

    public RSAPublicKey key() { return key; }

    public JwtDecoder decoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(key).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validator(ISSUER, AUDIENCE, clock));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Clock clock) {
        JwtTimestampValidator time = new JwtTimestampValidator(Duration.ZERO);
        time.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(time,
                new JwtClaimValidator<Object>(JwtClaimNames.ISS, iss -> iss != null && issuer.equals(iss.toString())),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience)),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, exp -> exp != null));
    }
}
