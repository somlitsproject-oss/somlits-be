package so.molfr.somlits.settings;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(scanBasePackages = {"so.molfr.somlits.settings", "so.molfr.somlits.platform"},
        exclude = UserDetailsServiceAutoConfiguration.class)
public class SettingsApplication {
    public static void main(String[] args) {
        SpringApplication.run(SettingsApplication.class, args);
    }
}
