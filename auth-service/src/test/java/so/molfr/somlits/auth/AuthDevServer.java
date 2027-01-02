package so.molfr.somlits.auth;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.auth.model.AccountKind;
import so.molfr.somlits.auth.client.SmsSender;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.test.DevUsers;
import org.springframework.boot.SpringApplication;
import so.molfr.somlits.test.DevConfig;
import so.molfr.somlits.test.TestDatabase;

/** Press play to run this service alone, with a throwaway database that is empty after each restart. */
public class AuthDevServer {
    public static void main(String[] args) {
        for (Map.Entry<String, String> property : TestDatabase.properties().entrySet()) {
            System.setProperty(property.getKey(), property.getValue());
        }
        SpringApplication.from(AuthApplication::main).with(DevConfig.class, Sample.class).run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Sample {
        @Bean
        SmsSender printSms() {
            return (phone, code) -> System.out.println("\n>>> SMS to " + phone + ": your code is " + code + "\n");
        }

        @Bean
        ApplicationRunner people(AccountService accounts, Clock clock) {
            return args -> {
                var db = TestDatabase.admin();
                for (var user : DevUsers.ALL) {
                    db.update("INSERT INTO auth.auth_account (account_id, kind, external_issuer, external_subject, "
                            + "status, created_at) VALUES (?, 'STAFF', ?, ?, 'ACTIVE', now())",
                            user.id(), DevStaff.ISSUER, user.subject());
                    if (user.role() != null) accounts.grantRole(user.id(), user.role(), Scope.NATIONAL, null, null);
                }
                // Only a supervisor may ask for a staff account (approval A3), so hand testing needs one.
                UUID supervisor = accounts.linkStaffAccount(null, DevStaff.ISSUER, "dev-supervisor");
                accounts.grantRole(supervisor, "R13", Scope.district("0703"), null, null);
                System.out.println("SUPERVISOR token (R13, district 0703):\n"
                        + DevStaff.token("dev-supervisor", clock.instant(), true));
                accounts.createPinAccount(UUID.randomUUID(), "+252610000001", AccountKind.OWNER);
                System.out.println("Owner phone for PIN tests: +252610000001");
                System.out.println("Clerk account id (no role yet): " + DevUsers.CLERK.id());
            };
        }
    }
}
