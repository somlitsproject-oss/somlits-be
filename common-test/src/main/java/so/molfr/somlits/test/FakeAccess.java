package so.molfr.somlits.test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;

/** Replaces the auth service in the tests of the other services. */
public class FakeAccess implements AccessClient {
    private final Map<String, Access> users = new ConcurrentHashMap<>();

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {
        @Bean
        @Primary
        FakeAccess fakeAccess() {
            return new FakeAccess();
        }
    }

    /** A signed-in person with at most one role. */
    public ServiceTest.Staff add(String role, Scope scope, Instant now) {
        String subject = UUID.randomUUID().toString();
        UUID id = UUID.randomUUID();
        users.put(subject, new Access(id, true, role == null ? List.of() : List.of(new Grant(role, scope))));
        return new ServiceTest.Staff(id, DevStaff.token(subject, now, true));
    }

    /** Gives a person another role, or none, as the auth service would. */
    public void change(UUID accountId, String role, Scope scope) {
        for (Map.Entry<String, Access> user : users.entrySet()) {
            if (accountId.equals(user.getValue().accountId())) {
                List<Grant> grants = new ArrayList<>();
                if (role != null) {
                    grants.add(new Grant(role, scope));
                }
                user.setValue(new Access(accountId, true, grants));
            }
        }
    }

    @Override
    public Access accessOf(String issuer, String subject) {
        return users.getOrDefault(subject, Access.NONE);
    }
}
