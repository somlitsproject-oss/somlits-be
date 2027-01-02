package so.molfr.somlits.auth.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import so.molfr.somlits.platform.OwnTokens;

/** Issues access tokens for owners and keepers. Standard signed JWTs; no home-made format. */
@Component
public class Tokens {
    public static final String ISSUER = OwnTokens.ISSUER;

    private final NimbusJwtEncoder encoder;
    private final Clock clock;

    Tokens(OwnTokens own, @Value("${somlits.auth.token-private-key}") String base64Key, Clock clock) {
        try {
            RSAPrivateKey signing = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64Key)));
            // A pair that does not match would sign tokens that nobody accepts.
            if (!signing.getModulus().equals(own.key().getModulus())) {
                throw new IllegalStateException("The token private and public keys are not a pair");
            }
            this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(
                    new JWKSet(new RSAKey.Builder(own.key()).privateKey(signing).build())));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("somlits.auth.token-private-key must be a base64 PKCS#8 RSA key", e);
        }
        this.clock = clock;
    }

    public String access(UUID accountId, UUID sessionId, Duration life) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER).subject(accountId.toString())
                .audience(List.of(OwnTokens.AUDIENCE)).issuedAt(now).expiresAt(now.plus(life))
                .claim("sid", sessionId.toString()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
                .getTokenValue();
    }
}
