package so.molfr.somlits.settings;

import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import so.molfr.somlits.settings.model.OrgUnit;
import so.molfr.somlits.settings.service.OrgService;
import org.springframework.boot.SpringApplication;
import so.molfr.somlits.test.DevConfig;
import so.molfr.somlits.test.DevAccessConfig;
import so.molfr.somlits.test.TestDatabase;

/** Press play to run this service alone, with a throwaway database that is empty after each restart. */
public class SettingsDevServer {
    public static void main(String[] args) {
        for (Map.Entry<String, String> property : TestDatabase.properties().entrySet()) {
            System.setProperty(property.getKey(), property.getValue());
        }
        SpringApplication.from(SettingsApplication::main).with(DevConfig.class, DevAccessConfig.class, Sample.class).run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Sample {
        @Bean
        ApplicationRunner government(OrgService org) {
            return args -> org.addUnits(List.of(
                    new OrgUnit("S1", "STATE", "Test State", null, true),
                    new OrgUnit("07", "REGION", "Test Region 07", "S1", true),
                    new OrgUnit("22", "REGION", "Test Region 22", "S1", true),
                    new OrgUnit("0703", "DISTRICT", "Test District 0703", "07", true),
                    new OrgUnit("2201", "DISTRICT", "Test District 2201", "22", true),
                    new OrgUnit("2202", "DISTRICT", "Test District 2202", "22", true)));
        }
    }
}
