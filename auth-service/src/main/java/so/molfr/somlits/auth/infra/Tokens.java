package so.molfr.somlits.auth.infra;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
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

    private final OwnTokens own;
    private final Clock clock;

    Tokens(OwnTokens own, Clock clock) {
        this.own = own;
        this.clock = clock;
    }

    public String access(UUID accountId, UUID sessionId, Duration life) {
        Instant now = clock.instant();
        var claims = JwtClaimsSet.builder().issuer(ISSUER).subject(accountId.toString())
                .audience(List.of(OwnTokens.AUDIENCE)).issuedAt(now).expiresAt(now.plus(life))
                .claim("sid", sessionId.toString()).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(own.key()))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
