package so.molfr.somlits.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.sync.client.OwnerModules;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.test.DevAccessConfig;
import so.molfr.somlits.test.DevConfig;
import so.molfr.somlits.test.DevUsers;
import so.molfr.somlits.test.TestDatabase;

/**
 * Press play to run this service alone, with a throwaway database. Tablet numbers come from the ID service, so run
 * that too. Registry and health are stand-ins that accept every record.
 */
public class SyncDevServer {
    public static void main(String[] args) {
        Map<String, String> properties = TestDatabase.properties();
        for (Map.Entry<String, String> property : properties.entrySet()) {
            System.setProperty(property.getKey(), property.getValue());
        }
        System.setProperty("SOMLITS_SYNC_BATCH_KEY", properties.get("SOMLITS_TOKEN_PRIVATE_KEY"));
        System.setProperty("somlits.sync.require-encryption", "false");
        SpringApplication.from(SyncApplication::main)
                .with(DevConfig.class, DevAccessConfig.class, Sample.class).run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Sample {
        @Bean
        @Primary
        OwnerModules acceptEverything() {
            return new OwnerModules() {
                @Override
                public boolean knows(String source) {
                    return source.equals("registry") || source.equals("health");
                }

                @Override
                public OwnerAnswer deliver(String source, Delivery delivery) {
                    String number = "DEV-" + UUID.randomUUID().toString().substring(0, 8);
                    return new OwnerAnswer("ACCEPTED", number, null, null);
                }

                @Override
                public JsonNode changes(String source, String district, String cursor, int limit) {
                    return JsonNodeFactory.instance.objectNode().put("cursor", cursor).put("district", district);
                }
            };
        }

        @Bean
        ApplicationRunner officer() {
            // A tablet's officer needs a role in its district, so hand testing assigns the dev administrator.
            return args -> System.out.println("Assign tablets to account " + DevUsers.ADMIN.id()
                    + " and use the ADMIN token below.");
        }
    }
}
