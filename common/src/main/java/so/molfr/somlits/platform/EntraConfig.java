package so.molfr.somlits.platform;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Staff sign-in is off until the Entra tenant is configured. */
@Configuration
@ConditionalOnProperty("somlits.auth.entra.issuer")
class EntraConfig {
    @Bean
    StaffIssuer entraIssuer(@Value("${somlits.auth.entra.issuer}") String issuer,
                            @Value("${somlits.auth.entra.jwk-set-uri}") String jwkSetUri,
                            @Value("${somlits.auth.entra.audience}") String audience, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(OwnTokens.validator(issuer, audience, clock));
        return new StaffIssuer(issuer, decoder);
    }
}
