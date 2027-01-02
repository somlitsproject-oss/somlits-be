package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.LoginAttempt;
import so.molfr.somlits.auth.util.DbTime;

/**
 * The login_attempt table: wrong-PIN counters.
 * Named parameters (:phone) are used because some values appear several times in one statement.
 */
@Repository
public class LoginAttemptRepository {
    private static final String COUNT_TRY =
            "INSERT INTO auth.login_attempt AS a (phone, failed_count, updated_at) VALUES (:phone, 1, :now) "
            + "ON CONFLICT (phone) DO UPDATE SET "
            + "updated_at = :now, "
            + "failed_count = CASE WHEN a.locked_until <= :now THEN 1 ELSE a.failed_count + 1 END, "
            + "locked_until = CASE WHEN a.locked_until <= :now THEN NULL "
            + "WHEN a.failed_count + 1 >= :max THEN coalesce(a.locked_until, :until) "
            + "ELSE a.locked_until END "
            + "RETURNING failed_count, locked_until, lock_count";

    // The count of locks starts again after a day.
    private static final String COUNT_LOCK =
            "UPDATE auth.login_attempt SET "
            + "lock_count = CASE WHEN lock_count_since > :dayAgo THEN lock_count + 1 ELSE 1 END, "
            + "lock_count_since = CASE WHEN lock_count_since > :dayAgo THEN lock_count_since ELSE :now END "
            + "WHERE phone = :phone RETURNING lock_count";

    private final NamedParameterJdbcTemplate jdbc;

    public LoginAttemptRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds one try and starts a lock when the limit is reached. */
    public LoginAttempt countTry(String phone, Instant now, int max, Instant lockUntil) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("phone", phone);
        params.addValue("now", DbTime.toTimestamp(now));
        params.addValue("max", max);
        params.addValue("until", DbTime.toTimestamp(lockUntil));
        Map<String, Object> row = jdbc.queryForMap(COUNT_TRY, params);
        return new LoginAttempt((Integer) row.get("failed_count"), DbTime.toInstant(row.get("locked_until")),
                (Integer) row.get("lock_count"));
    }

    /** Returns how many locks this phone has had within the last day, this one included. */
    public int countLock(String phone, Instant now, Instant dayAgo) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("phone", phone);
        params.addValue("now", DbTime.toTimestamp(now));
        params.addValue("dayAgo", DbTime.toTimestamp(dayAgo));
        return jdbc.queryForObject(COUNT_LOCK, params, Integer.class);
    }

    /** After a correct PIN. The count of locks is kept. */
    public void clearFailures(String phone) {
        jdbc.update("UPDATE auth.login_attempt SET failed_count = 0, locked_until = NULL WHERE phone = :phone",
                new MapSqlParameterSource("phone", phone));
    }

    /** After a new PIN: every counter starts again. */
    public void reset(String phone) {
        jdbc.update("UPDATE auth.login_attempt SET failed_count = 0, locked_until = NULL, lock_count = 0, "
                + "lock_count_since = NULL WHERE phone = :phone",
                new MapSqlParameterSource("phone", phone));
    }

    public void delete(String phone) {
        jdbc.update("DELETE FROM auth.login_attempt WHERE phone = :phone", new MapSqlParameterSource("phone", phone));
    }

    /** A blocked PIN (locks at or over the limit) is kept: removing its counter would lift the block. */
    public void deleteOld(Instant before, int locksBeforeReset) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("before", DbTime.toTimestamp(before));
        params.addValue("locks", locksBeforeReset);
        jdbc.update("DELETE FROM auth.login_attempt WHERE updated_at < :before AND lock_count < :locks", params);
    }
}
