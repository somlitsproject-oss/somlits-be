package so.molfr.somlits.platform;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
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

    // shortcut: every service holds the same secret. Before production, auth should sign with a
    // private key and the others check with its public key.
    private final SecretKey key;
    private final Clock clock;

    OwnTokens(@Value("${somlits.auth.token-secret}") String secret, Clock clock) {
        if (secret.length() < 32) throw new IllegalStateException("somlits.auth.token-secret needs 32 characters");
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.clock = clock;
    }

    public SecretKey key() { return key; }

    public JwtDecoder decoder() {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(validator(ISSUER, AUDIENCE, clock));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Clock clock) {
        var time = new JwtTimestampValidator(Duration.ZERO);
        time.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(time,
                new JwtClaimValidator<Object>(JwtClaimNames.ISS, iss -> iss != null && issuer.equals(iss.toString())),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience)),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, exp -> exp != null));
    }
}
