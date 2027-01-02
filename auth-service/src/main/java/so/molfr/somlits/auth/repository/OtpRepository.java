package so.molfr.somlits.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.auth.model.OtpChallenge;
import so.molfr.somlits.auth.util.DbTime;

/** The otp_challenge table: SMS codes and the tickets they give. */
@Repository
public class OtpRepository {
    private final JdbcTemplate jdbc;

    public OtpRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Parallel requests for one phone queue here, so the hourly limit cannot be overrun. */
    public void lockPhone(String phone) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", phone);
    }

    public long countForPhoneSince(String phone, Instant since) {
        return jdbc.queryForObject("SELECT count(*) FROM auth.otp_challenge WHERE phone = ? AND created_at > ?",
                Long.class, phone, DbTime.toTimestamp(since));
    }

    public long countAllSince(Instant since) {
        return jdbc.queryForObject("SELECT count(*) FROM auth.otp_challenge WHERE created_at > ?",
                Long.class, DbTime.toTimestamp(since));
    }

    public void insert(UUID id, String phone, String codeHash, Instant expiresAt, Instant createdAt) {
        jdbc.update("INSERT INTO auth.otp_challenge (challenge_id, phone, code_hash, attempts, expires_at, created_at) "
                + "VALUES (?, ?, ?, 0, ?, ?)",
                id, phone, codeHash, DbTime.toTimestamp(expiresAt), DbTime.toTimestamp(createdAt));
    }

    /** Moves a code that was never sent into the past. */
    public void backdate(UUID id, Instant earlier) {
        jdbc.update("UPDATE auth.otp_challenge SET created_at = ?, expires_at = ? WHERE challenge_id = ?",
                DbTime.toTimestamp(earlier), DbTime.toTimestamp(earlier), id);
    }

    /**
     * Counts one try against the newest code of this phone and returns it.
     * Returns null when that code is used, expired or has no tries left.
     */
    public OtpChallenge countTry(String phone, Instant now, int maxAttempts) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "UPDATE auth.otp_challenge SET attempts = attempts + 1 "
                + "WHERE challenge_id = (SELECT challenge_id FROM auth.otp_challenge WHERE phone = ? "
                + "ORDER BY created_at DESC LIMIT 1) "
                + "AND used_at IS NULL AND expires_at > ? AND attempts < ? "
                + "RETURNING challenge_id, code_hash",
                phone, DbTime.toTimestamp(now), maxAttempts);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new OtpChallenge((UUID) row.get("challenge_id"), (String) row.get("code_hash"));
    }

    /** Returns false when another request used the code first. */
    public boolean markUsed(UUID id, Instant usedAt, String ticketHash, Instant ticketExpires) {
        int rowsChanged = jdbc.update("UPDATE auth.otp_challenge SET used_at = ?, ticket_hash = ?, ticket_expires = ? "
                + "WHERE challenge_id = ? AND used_at IS NULL",
                DbTime.toTimestamp(usedAt), ticketHash, DbTime.toTimestamp(ticketExpires), id);
        return rowsChanged > 0;
    }

    /** A ticket works once. Returns its phone, or null when it is wrong, expired or used. */
    public String takeTicket(String ticketHash, Instant now) {
        List<String> phones = jdbc.queryForList("UPDATE auth.otp_challenge SET ticket_hash = NULL "
                + "WHERE ticket_hash = ? AND ticket_expires > ? RETURNING phone",
                String.class, ticketHash, DbTime.toTimestamp(now));
        if (phones.isEmpty()) {
            return null;
        }
        return phones.get(0);
    }

    /** Deletes up to batch codes that expired before the given time and returns how many. */
    public int deleteExpired(Instant before, int batch) {
        return jdbc.update("DELETE FROM auth.otp_challenge WHERE challenge_id IN "
                + "(SELECT challenge_id FROM auth.otp_challenge WHERE expires_at < ? LIMIT ?)",
                DbTime.toTimestamp(before), batch);
    }
}
