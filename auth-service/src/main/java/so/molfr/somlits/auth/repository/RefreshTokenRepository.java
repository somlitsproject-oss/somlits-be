package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.RefreshSession;
import so.molfr.somlits.auth.util.DbTime;

/** The refresh_token table: sign-in sessions. Only hashes of tokens are stored. */
@Repository
public class RefreshTokenRepository {
    private final JdbcTemplate jdbc;

    public RefreshTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(String tokenHash, UUID accountId, UUID sessionId, Instant expiresAt, Instant startedAt) {
        jdbc.update("INSERT INTO auth.refresh_token "
                + "(token_hash, account_id, session_id, expires_at, session_started_at) VALUES (?, ?, ?, ?, ?)",
                tokenHash, accountId, sessionId, DbTime.toTimestamp(expiresAt), DbTime.toTimestamp(startedAt));
    }

    public boolean isSessionLive(String sessionId) {
        long live = jdbc.queryForObject(
                "SELECT count(*) FROM auth.refresh_token WHERE session_id = ?::uuid AND revoked_at IS NULL",
                Long.class, sessionId);
        return live > 0;
    }

    /** The account this token belongs to, or null. */
    public UUID findAccountId(String tokenHash) {
        List<UUID> ids = jdbc.queryForList("SELECT account_id FROM auth.refresh_token WHERE token_hash = ?",
                UUID.class, tokenHash);
        if (ids.isEmpty()) {
            return null;
        }
        return ids.get(0);
    }

    /** Marks a good, unused token as used. Returns null when the token is not good or already used. */
    public RefreshSession use(String tokenHash, Instant now) {
        return first("UPDATE auth.refresh_token SET used_at = ? "
                + "WHERE token_hash = ? AND used_at IS NULL AND revoked_at IS NULL AND expires_at > ? "
                + "RETURNING account_id, session_id, session_started_at",
                DbTime.toTimestamp(now), tokenHash, DbTime.toTimestamp(now));
    }

    /** A token used a moment ago whose successor was never used: the reply was probably lost. */
    public RefreshSession findLostReply(String tokenHash, Instant now, Instant usedAfter) {
        return first("SELECT account_id, session_id, session_started_at FROM auth.refresh_token r "
                + "WHERE token_hash = ? AND revoked_at IS NULL AND expires_at > ? AND used_at > ? "
                + "AND NOT EXISTS (SELECT 1 FROM auth.refresh_token n "
                + "WHERE n.session_id = r.session_id AND n.used_at > r.used_at AND n.revoked_at IS NULL)",
                tokenHash, DbTime.toTimestamp(now), DbTime.toTimestamp(usedAfter));
    }

    /** Marked used too: if the replaced token ever turns up, the session ends. */
    public void replaceUnused(UUID sessionId, Instant now) {
        jdbc.update("UPDATE auth.refresh_token SET used_at = ?, revoked_at = ? "
                + "WHERE session_id = ? AND used_at IS NULL AND revoked_at IS NULL",
                DbTime.toTimestamp(now), DbTime.toTimestamp(now), sessionId);
    }

    /** Ends the session of a token that was already used. Returns how many tokens were ended. */
    public int revokeSessionOfUsedToken(String tokenHash, Instant now) {
        return jdbc.update("UPDATE auth.refresh_token SET revoked_at = ? WHERE revoked_at IS NULL AND session_id = "
                + "(SELECT session_id FROM auth.refresh_token WHERE token_hash = ? AND used_at IS NOT NULL)",
                DbTime.toTimestamp(now), tokenHash);
    }

    public void revokeSession(UUID sessionId, Instant now) {
        jdbc.update("UPDATE auth.refresh_token SET revoked_at = ? WHERE session_id = ? AND revoked_at IS NULL",
                DbTime.toTimestamp(now), sessionId);
    }

    public void revokeAll(UUID accountId, Instant now) {
        jdbc.update("UPDATE auth.refresh_token SET revoked_at = ? WHERE account_id = ? AND revoked_at IS NULL",
                DbTime.toTimestamp(now), accountId);
    }

    /** Deletes up to batch tokens that expired before the given time and returns how many. */
    public int deleteExpired(Instant before, int batch) {
        return jdbc.update("DELETE FROM auth.refresh_token WHERE token_hash IN "
                + "(SELECT token_hash FROM auth.refresh_token WHERE expires_at < ? LIMIT ?)",
                DbTime.toTimestamp(before), batch);
    }

    private RefreshSession first(String sql, Object... params) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, params);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new RefreshSession((UUID) row.get("account_id"), (UUID) row.get("session_id"),
                DbTime.toInstant(row.get("session_started_at")));
    }
}
