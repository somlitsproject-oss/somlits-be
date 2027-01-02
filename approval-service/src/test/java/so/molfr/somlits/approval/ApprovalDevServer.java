package so.molfr.somlits.approval;

import java.util.Map;
import org.springframework.boot.SpringApplication;
import so.molfr.somlits.test.DevAccessConfig;
import so.molfr.somlits.test.DevConfig;
import so.molfr.somlits.test.TestDatabase;

/** Press play to run this service alone, with a throwaway database that is empty after each restart. */
public class ApprovalDevServer {
    public static void main(String[] args) {
        for (Map.Entry<String, String> property : TestDatabase.properties().entrySet()) {
            System.setProperty(property.getKey(), property.getValue());
        }
        SpringApplication.from(ApprovalApplication::main).with(DevConfig.class, DevAccessConfig.class).run(args);
    }
}
