package so.molfr.somlits.audit.svc.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.audit.svc.model.ChainCheck;
import so.molfr.somlits.audit.svc.model.ChainRow;
import so.molfr.somlits.audit.svc.model.ChainTail;
import so.molfr.somlits.audit.svc.model.PendingEntry;
import so.molfr.somlits.audit.svc.model.SignedCheck;

/**
 * The sealing queue, the hash chain, its anchors and the check results.
 * Rows are read by column position here, because the order of the columns is what gets hashed.
 */
@Repository
public class ChainRepository {
    public static final int BATCH = 5000;

    // Every column as text, so the check rebuilds exactly the bytes that were sealed. Never change the order.
    private static final String COLUMNS =
            "e.entry_id::text, e.event_no::text, (extract(epoch FROM e.occurred_at) * 1000000)::bigint::text, "
            + "(extract(epoch FROM e.recorded_at) * 1000000)::bigint::text, e.action, e.outcome, e.actor_id::text, "
            + "e.actor_label, e.actor_role, e.channel, e.device_id, e.ip_address, e.latitude::text, "
            + "e.longitude::text, e.district_code, e.record_type, e.record_id, e.old_value, e.new_value, e.reason, "
            + "e.correlation_id";
    private static final int FIELDS = 21;

    /**
     * The oldest rows of the queue, each looked up by key. A plain join reads the whole month instead.
     * Column 4 is set when the entry is already in the chain; the entry columns are null when there is no entry.
     */
    public static final String WAITING = "SELECT p.event_no, p.occurred_at, p.entry_id, c.sealed, " + COLUMNS + " "
            + "FROM (SELECT * FROM audit.audit_pending ORDER BY event_no LIMIT " + BATCH + ") p "
            + "LEFT JOIN LATERAL (SELECT * FROM audit.audit_entry x "
            + "WHERE x.entry_id = p.entry_id AND x.occurred_at = p.occurred_at OFFSET 0) e ON true "
            + "LEFT JOIN LATERAL (SELECT true AS sealed FROM audit.audit_chain y "
            + "WHERE y.entry_id = p.entry_id OFFSET 0) c ON true "
            + "ORDER BY p.event_no";

    /** Counts entries still waiting after a minute, among the oldest in the queue; each is looked up by key. */
    public static final String LATE =
            "SELECT count(*) FROM (SELECT * FROM audit.audit_pending ORDER BY event_no LIMIT 100) p "
            + "JOIN LATERAL (SELECT x.recorded_at FROM audit.audit_entry x "
            + "WHERE x.entry_id = p.entry_id AND x.occurred_at = p.occurred_at OFFSET 0) e ON true "
            + "WHERE e.recorded_at < now() - interval '1 minute'";

    private final JdbcTemplate jdbc;

    public ChainRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------- sealing ----------

    /** False when another copy of the app is sealing now. The lock lasts until the transaction ends. */
    public boolean tryLockSealing() {
        return jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtext('audit.seal'))", Boolean.class);
    }

    public List<PendingEntry> findWaiting() {
        return jdbc.query(WAITING, new PendingMapper());
    }

    /** The end of the chain, or chain number 0 with an empty hash when nothing is sealed yet. */
    public ChainTail findTail() {
        List<ChainTail> tail = jdbc.query(
                "SELECT chain_no, hash FROM audit.audit_chain ORDER BY chain_no DESC LIMIT 1", new TailMapper());
        if (tail.isEmpty()) {
            return new ChainTail(0, new byte[32]);
        }
        return tail.get(0);
    }

    /** Each link is: chain_no, entry_id, occurred_at, version, prev_hash, hash, sealed_at. */
    public void insertLinks(List<Object[]> links) {
        jdbc.batchUpdate("INSERT INTO audit.audit_chain "
                + "(chain_no, entry_id, occurred_at, version, prev_hash, hash, sealed_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)", links);
    }

    /** Each item holds one event_no. */
    public void deletePending(List<Object[]> eventNos) {
        jdbc.batchUpdate("DELETE FROM audit.audit_pending WHERE event_no = ?", eventNos);
    }

    public long countLate() {
        return jdbc.queryForObject(LATE, Long.class);
    }

    // ---------- checking ----------

    /** Returns null when the chain has no such row. */
    public byte[] findHash(long chainNo) {
        List<byte[]> hashes = jdbc.queryForList("SELECT hash FROM audit.audit_chain WHERE chain_no = ?",
                byte[].class, chainNo);
        if (hashes.isEmpty()) {
            return null;
        }
        return hashes.get(0);
    }

    /** The next rows of the chain after the given number, each with its entry. */
    public List<ChainRow> findRowsAfter(long chainNo) {
        String sql = "SELECT c.chain_no, c.prev_hash, c.hash, " + COLUMNS + " FROM audit.audit_chain c "
                + "LEFT JOIN audit.audit_entry e ON e.entry_id = c.entry_id AND e.occurred_at = c.occurred_at "
                + "WHERE c.chain_no > ? ORDER BY c.chain_no LIMIT " + BATCH;
        return jdbc.query(sql, new ChainRowMapper(), chainNo);
    }

    /** The first anchored row that is no longer in the chain, or null. */
    public Long findLostAnchor() {
        List<Long> lost = jdbc.queryForList("SELECT a.chain_no FROM audit.audit_anchor a WHERE NOT EXISTS ("
                + "SELECT 1 FROM audit.audit_chain c WHERE c.chain_no = a.chain_no AND c.hash = a.hash) "
                + "ORDER BY a.chain_no LIMIT 1", Long.class);
        if (lost.isEmpty()) {
            return null;
        }
        return lost.get(0);
    }

    public boolean isInChain(long chainNo, byte[] hash) {
        long rows = jdbc.queryForObject("SELECT count(*) FROM audit.audit_chain WHERE chain_no = ? AND hash = ?",
                Long.class, chainNo, hash);
        return rows == 1;
    }

    /**
     * Entries that are neither in the chain nor waiting. One statement, so an entry moving from the queue
     * to the chain meanwhile is not reported. With since null, all entries are looked at.
     */
    public long countOutsideChain(Instant since) {
        Timestamp from = null;
        if (since != null) {
            from = Timestamp.from(since);
        }
        return jdbc.queryForObject("SELECT count(*) FROM audit.audit_entry e "
                + "WHERE NOT EXISTS (SELECT 1 FROM audit.audit_chain c "
                + "WHERE c.entry_id = e.entry_id AND c.occurred_at = e.occurred_at) "
                + "AND NOT EXISTS (SELECT 1 FROM audit.audit_pending p "
                + "WHERE p.entry_id = e.entry_id AND p.occurred_at = e.occurred_at) "
                + "AND (?::timestamptz IS NULL OR e.occurred_at >= ?::timestamptz)",
                Long.class, from, from);
    }

    public long findLastChainNo() {
        return jdbc.queryForObject("SELECT coalesce(max(chain_no), 0) FROM audit.audit_chain", Long.class);
    }

    // ---------- anchors and check results ----------

    public void insertAnchor(Instant anchoredAt, long chainNo, byte[] hash, String location) {
        jdbc.update("INSERT INTO audit.audit_anchor (anchored_at, chain_no, hash, location) VALUES (?, ?, ?, ?)",
                Timestamp.from(anchoredAt), chainNo, hash, location);
    }

    /** The anchors noted for this file. */
    public List<ChainTail> findAnchors(String location) {
        return jdbc.query("SELECT chain_no, hash FROM audit.audit_anchor WHERE location = ?", new TailMapper(),
                location);
    }

    public void insertCheck(ChainCheck check, byte[] mac) {
        jdbc.update("INSERT INTO audit.audit_check (checked_at, ok, checked_through, broken_at, problem, mac) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
                Timestamp.from(check.getCheckedAt()), check.isOk(), check.getCheckedThrough(), check.getBrokenAt(),
                check.getProblem(), mac);
    }

    public List<SignedCheck> findChecksNewestFirst() {
        return jdbc.query("SELECT checked_at, ok, checked_through, broken_at, problem, mac FROM audit.audit_check "
                + "ORDER BY checked_at DESC, check_no DESC", new CheckMapper());
    }

    // ---------- row mappers ----------

    /** The hashed fields, starting at the given column. */
    private static List<String> fields(ResultSet rs, int firstColumn) throws SQLException {
        List<String> fields = new ArrayList<>(FIELDS);
        for (int i = 0; i < FIELDS; i++) {
            fields.add(rs.getString(firstColumn + i));
        }
        return fields;
    }

    private static class PendingMapper implements RowMapper<PendingEntry> {
        @Override
        public PendingEntry mapRow(ResultSet rs, int rowNumber) throws SQLException {
            boolean alreadySealed = rs.getObject(4) != null;
            boolean entryMissing = rs.getString(5) == null;
            UUID entryId = null;
            if (!alreadySealed && !entryMissing) {
                entryId = rs.getObject(3, UUID.class);
            }
            return new PendingEntry(rs.getLong(1), entryId, rs.getTimestamp(2).toInstant(), fields(rs, 5));
        }
    }

    private static class ChainRowMapper implements RowMapper<ChainRow> {
        @Override
        public ChainRow mapRow(ResultSet rs, int rowNumber) throws SQLException {
            return new ChainRow(rs.getLong(1), rs.getBytes(2), rs.getBytes(3), fields(rs, 4));
        }
    }

    private static class TailMapper implements RowMapper<ChainTail> {
        @Override
        public ChainTail mapRow(ResultSet rs, int rowNumber) throws SQLException {
            return new ChainTail(rs.getLong(1), rs.getBytes(2));
        }
    }

    private static class CheckMapper implements RowMapper<SignedCheck> {
        @Override
        public SignedCheck mapRow(ResultSet rs, int rowNumber) throws SQLException {
            ChainCheck check = new ChainCheck(rs.getTimestamp(1).toInstant(), rs.getBoolean(2), rs.getLong(3),
                    rs.getObject(4, Long.class), rs.getString(5));
            return new SignedCheck(check, rs.getBytes(6));
        }
    }
}
