package so.molfr.somlits.test;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/** A real PostgreSQL 16, one per running service. The service signs in as somlits_app, migrations as postgres. */
public final class TestDatabase {
    private static EmbeddedPostgres postgres;

    private TestDatabase() {}

    public static synchronized Map<String, String> properties() {
        if (postgres == null) {
            try {
                postgres = EmbeddedPostgres.builder()
                        .setLocaleConfig("encoding", "UTF8").setLocaleConfig("locale", "C").start();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            admin().execute("CREATE ROLE somlits_app LOGIN PASSWORD 'local-only'");
        }
        return Map.of(
                "SOMLITS_DB_URL", postgres.getJdbcUrl("postgres", "postgres"),
                "SOMLITS_DB_USER", "somlits_app", "SOMLITS_DB_PASSWORD", "local-only",
                "SOMLITS_DB_OWNER", "postgres", "SOMLITS_DB_OWNER_PASSWORD", "postgres",
                "SOMLITS_TOKEN_SECRET", "local-only-token-secret-not-for-production",
                "SOMLITS_PIN_PEPPER", "local-only-pin-pepper-not-for-production-x",
                "SOMLITS_INTERNAL_KEY", "local-only-internal-key-not-for-production");
    }

    public static JdbcTemplate admin() {
        return new JdbcTemplate(postgres.getPostgresDatabase());
    }
}
