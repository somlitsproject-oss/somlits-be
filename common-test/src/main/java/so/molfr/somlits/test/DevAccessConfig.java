package so.molfr.somlits.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.platform.RemoteAccessClient;
import so.molfr.somlits.security.AccessClient;

/** Lets a service run alone: the dev users need no auth service. Anyone else is asked for there. */
@TestConfiguration(proxyBeanMethods = false)
public class DevAccessConfig {
    @Bean
    @Primary
    AccessClient devAccess(RemoteAccessClient auth) {
        return (issuer, subject) -> DevUsers.ALL.stream()
                .filter(u -> DevStaff.ISSUER.equals(issuer) && u.subject().equals(subject))
                .findFirst().map(DevUsers.User::access)
                .orElseGet(() -> auth.accessOf(issuer, subject));
    }
}
