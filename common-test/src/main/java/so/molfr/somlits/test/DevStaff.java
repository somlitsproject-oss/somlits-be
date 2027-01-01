package so.molfr.somlits.test;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import so.molfr.somlits.platform.OwnTokens;
import so.molfr.somlits.platform.StaffIssuer;

/**
 * Stands in for Entra ID. One fixed key, so a token printed by one service works on the others.
 * Lives in a test-scope module, so it cannot be switched on in production.
 */
public final class DevStaff {
    public static final String ISSUER = "https://staff.dev.local";
    private static final SecretKeySpec KEY = new SecretKeySpec(
            "local-only-staff-key-not-for-production".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

    private DevStaff() {}

    public static StaffIssuer issuer(Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(OwnTokens.validator(ISSUER, OwnTokens.AUDIENCE, clock));
        return new StaffIssuer(ISSUER, decoder);
    }

    public static String token(String subject, Instant now, boolean mfa) {
        return token(ISSUER, OwnTokens.AUDIENCE, subject, now, mfa, Duration.ofHours(12));
    }

    public static String token(String issuer, String audience, String subject, Instant now, boolean mfa,
                               Duration life) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(subject)
                .issuedAt(now).expiresAt(now.plus(life))
                .claim("amr", mfa ? List.of("pwd", "mfa") : List.of("pwd")).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(KEY))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
