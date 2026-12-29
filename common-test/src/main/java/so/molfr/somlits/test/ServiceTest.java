package so.molfr.somlits.test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import so.molfr.somlits.platform.StaffIssuer;

/** One service alone, with its own database. Its neighbours are unreachable or faked. */
@SpringBootTest(properties = {
        "somlits.audit.seal-delay=PT1H",
        "somlits.audit.relay-delay=PT1H",
        "somlits.audit.anchor-file=target/audit-anchor.log",
        "somlits.services.audit=http://localhost:1",
        "somlits.services.settings=http://localhost:1",
        "somlits.auth.forbidden-role-pairs=R13:R22"})
@AutoConfigureMockMvc
@Import(ServiceTest.Fakes.class)
public abstract class ServiceTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean @Primary MutableClock testClock() { return new MutableClock(); }
        @Bean StaffIssuer staffIssuer(MutableClock clock) { return DevStaff.issuer(clock); }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.properties().forEach((k, v) -> registry.add(k, () -> v));
    }

    public record Reply(int status, JsonNode body, String retryAfter) {
        public String code() { return body.path("code").asText(); }
    }

    public record Staff(UUID id, String token) {}

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected MutableClock clock;
    protected JdbcTemplate admin;

    /** The service's tables, emptied before every test. */
    protected abstract String tables();

    @BeforeEach
    void emptyDatabase() {
        admin = TestDatabase.admin();
        clock.fix(null);
        clock.advance(Duration.ofHours(2)); // expires every cache and hourly limit
        // replica role skips the append-only triggers; only the database owner can do this.
        admin.execute("SET session_replication_role = replica; TRUNCATE " + tables()
                + ", outbox.audit_outbox CASCADE; SET session_replication_role = origin;");
    }

    /** headers are name/value pairs. */
    protected Reply call(String method, String url, String token, Object body, String... headers) throws Exception {
        var r = request(HttpMethod.valueOf(method), url);
        if (token != null) r.header("Authorization", "Bearer " + token);
        if (body != null) r.contentType("application/json").content(json.writeValueAsString(body));
        for (int i = 0; i < headers.length; i += 2) r.header(headers[i], headers[i + 1]);
        var response = mvc.perform(r).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Reply(response.getStatus(), text.isBlank() ? json.createObjectNode() : json.readTree(text),
                response.getHeader("Retry-After"));
    }

    protected static <T> List<T> parallel(int times, IntFunction<Callable<T>> task) throws Exception {
        try (var pool = Executors.newFixedThreadPool(Math.min(times, 20))) {
            var results = new ArrayList<T>();
            for (var f : pool.invokeAll(IntStream.range(0, times).mapToObj(task).toList())) results.add(f.get());
            return results;
        }
    }

    protected long count(String sql, Object... args) {
        return admin.queryForObject(sql, Long.class, args);
    }
}
