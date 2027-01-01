package so.molfr.somlits.auth.app;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

/** Removes codes, tokens and old sign-in counters, in batches so no long lock is held. */
@Component
public class Cleanup {
    private static final int BATCH = 10_000;

    private final JdbcClient db;
    private final Clock clock;
    private final SettingsClient settings;

    Cleanup(JdbcClient db, Clock clock, SettingsClient settings) {
        this.db = db;
        this.clock = clock;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${somlits.auth.cleanup-delay:PT1H}",
            initialDelayString = "${somlits.auth.cleanup-delay:PT1H}")
    public void run() {
        purge("auth.otp_challenge", "challenge_id", Duration.ofDays(1));
        purge("auth.refresh_token", "token_hash", Duration.ofDays(30));
        // A blocked PIN is kept: removing its counter would lift the block.
        db.sql("DELETE FROM auth.login_attempt WHERE updated_at < ? AND lock_count < ?")
                .params(Timestamp.from(clock.instant().minus(Duration.ofDays(30))),
                        settings.get(Key.PIN_LOCKS_BEFORE_RESET)).update();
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
