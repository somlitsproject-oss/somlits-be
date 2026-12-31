package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes codes and tokens long past their expiry, in batches so no long lock is held. */
@Component
public class Cleanup {
    private static final int BATCH = 10_000;

    private final JdbcClient db;
    private final Clock clock;

    Cleanup(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${somlits.auth.cleanup-delay:PT1H}",
            initialDelayString = "${somlits.auth.cleanup-delay:PT1H}")
    public void run() {
        purge("auth.otp_challenge", "challenge_id", Duration.ofDays(1));
        purge("auth.refresh_token", "token_hash", Duration.ofDays(30));
    }

    /** Table and column are constants above, never input. */
    private void purge(String table, String id, Duration keep) {
        String sql = "DELETE FROM " + table + " WHERE " + id + " IN (SELECT " + id + " FROM " + table
                + " WHERE expires_at < ? LIMIT " + BATCH + ")";
        Timestamp before = Timestamp.from(clock.instant().minus(keep));
        while (db.sql(sql).param(before).update() == BATCH) {
            // next batch
        }
    }
}
