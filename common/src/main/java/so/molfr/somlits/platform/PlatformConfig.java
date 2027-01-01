package so.molfr.somlits.platform;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

@Configuration
@EnableScheduling
public class PlatformConfig {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** A client for another SOMLITS service: short timeouts and the shared internal key. */
    public static RestClient serviceClient(String baseUrl, String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(2));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader(InternalKeyFilter.HEADER, internalKey).build();
    }
}
