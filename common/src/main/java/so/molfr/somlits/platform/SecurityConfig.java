package so.molfr.somlits.platform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.web.SecurityFilterChain;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;
import so.molfr.somlits.security.CallerToken;
import so.molfr.somlits.security.Grant;

/** Deny by default. The token proves who you are; SOMLITS tables decide what you may do. */
@Configuration
@EnableMethodSecurity
class SecurityConfig {
    @Bean
    SecurityFilterChain chain(HttpSecurity http, OwnTokens tokens, AccessClient access,
                              ObjectProvider<StaffIssuer> staff, Problems problems) throws Exception {
        Map<String, AuthenticationManager> issuers = new HashMap<>();
        issuers.put(OwnTokens.ISSUER, manager(tokens.decoder(), converter(access, false)));
        for (StaffIssuer staffIssuer : staff) {
            issuers.put(staffIssuer.issuer(), manager(staffIssuer.decoder(), converter(access, true)));
        }
        JwtIssuerAuthenticationManagerResolver resolver =
                new JwtIssuerAuthenticationManagerResolver(issuer -> issuers.get(issuer));

        return http
                .csrf(c -> c.disable()) // bearer tokens only, no cookies
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/v1/auth/otp", "/v1/auth/otp/verify", "/v1/auth/pin",
                                "/v1/auth/pin-login", "/v1/auth/refresh").permitAll()
                        // Only present on the dev server: Swagger is a test-scope dependency.
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll()
                        // Service-to-service: InternalKeyFilter checks the shared key.
                        .requestMatchers("/internal/**").permitAll()
                        .anyRequest().hasAuthority("ACTIVE"))
                .oauth2ResourceServer(o -> o
                        .authenticationManagerResolver(resolver)
                        .authenticationEntryPoint((req, res, e) -> problems.write(res, 401, "UNAUTHENTICATED", "Sign in"))
                        .accessDeniedHandler((req, res, e) -> problems.denied(req, res)))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, x) -> problems.write(res, 401, "UNAUTHENTICATED", "Sign in"))
                        .accessDeniedHandler((req, res, x) -> problems.denied(req, res)))
                .build();
    }

    private static AuthenticationManager manager(JwtDecoder decoder,
                                                 Converter<Jwt, AbstractAuthenticationToken> converter) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
        provider.setJwtAuthenticationConverter(converter);
        return authentication -> provider.authenticate(authentication);
    }

    private static Converter<Jwt, AbstractAuthenticationToken> converter(AccessClient client, boolean staff) {
        return jwt -> {
            boolean mfa = !staff || jwt.getClaimAsStringList("amr") != null
                    && jwt.getClaimAsStringList("amr").contains("mfa");
            String session = staff ? null : jwt.getClaimAsString("sid"); // staff sessions belong to Entra ID
            // Entra's sub differs per application; oid is the id an administrator can look up.
            String subject = staff && jwt.getClaimAsString("oid") != null ? jwt.getClaimAsString("oid") : jwt.getSubject();
            Access access = mfa ? client.accessOf(jwt.getClaimAsString("iss"), subject, session) : Access.NONE;
            // A session with no account behind it has ended: 401, so the app signs in again.
            if (session != null && access.accountId() == null && access != Access.UNAVAILABLE) {
                throw new InvalidBearerTokenException("This sign-in has ended");
            }
            List<GrantedAuthority> authorities = new ArrayList<>();
            if (access.active()) {
                authorities.add(new SimpleGrantedAuthority("ACTIVE"));
                for (Grant grant : access.grants()) {
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + grant.roleCode()));
                }
            }
            return new CallerToken(jwt, authorities, access);
        };
    }
}
