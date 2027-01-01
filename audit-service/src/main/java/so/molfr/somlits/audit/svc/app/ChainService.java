package so.molfr.somlits.audit.svc.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.audit.svc.domain.ChainHash;

/** Seals saved entries into the hash chain, anchors the tail and checks the chain. */
@Service
public class ChainService {
    private static final Logger log = LoggerFactory.getLogger(ChainService.class);
    private static final int BATCH = 5000;
    private static final int ROUNDS = 40; // so one run cannot hold the scheduler for ever

    // Every column as text, so the check rebuilds exactly the bytes that were sealed.
    private static final String COLUMNS = """
            e.entry_id::text, e.event_no::text, (extract(epoch FROM e.occurred_at) * 1000000)::bigint::text,
            (extract(epoch FROM e.recorded_at) * 1000000)::bigint::text, e.action, e.outcome, e.actor_id::text,
            e.actor_label, e.actor_role, e.channel, e.device_id, e.ip_address, e.latitude::text, e.longitude::text,
            e.district_code, e.record_type, e.record_id, e.old_value, e.new_value, e.reason, e.correlation_id""";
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
    public static final String LATE = """
            SELECT count(*) FROM (SELECT * FROM audit.audit_pending ORDER BY event_no LIMIT 100) p
            JOIN LATERAL (SELECT x.recorded_at FROM audit.audit_entry x
              WHERE x.entry_id = p.entry_id AND x.occurred_at = p.occurred_at OFFSET 0) e ON true
            WHERE e.recorded_at < now() - interval '1 minute'""";

    public record Check(Instant checkedAt, boolean ok, long checkedThrough, Long brokenAt, String problem) {}

    private record Row(long chainNo, UUID entryId, Instant occurredAt, byte[] previous, byte[] hash,
                       List<String> fields) {}

    private final JdbcClient db;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Path anchorFile;
    private final byte[] key;

    ChainService(JdbcClient db, JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock clock,
                 @Value("${somlits.audit.anchor-file:audit-anchor.log}") Path anchorFile,
                 @Value("${somlits.audit.chain-key}") String chainKey) {
        if (chainKey.length() < 32) throw new IllegalStateException("somlits.audit.chain-key needs 32 characters");
        this.key = chainKey.getBytes(StandardCharsets.UTF_8);
        this.db = db;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
        this.anchorFile = anchorFile;
    }

    /** One sealer at a time, even with several copies of the app. Returns how many entries were chained. */
    @Scheduled(fixedDelayString = "${somlits.audit.seal-delay:PT5S}", initialDelayString = "${somlits.audit.seal-delay:PT5S}")
    public int seal() {
        int total = 0;
        for (int round = 0; round < ROUNDS; round++) {
            Sealed batch = tx.execute(status -> sealBatch());
            total += batch.chained();
            if (batch.taken() < BATCH) break;
        }
        return total;
    }

    private record Sealed(int taken, int chained) {}

    private Sealed sealBatch() {
        boolean mine = db.sql("SELECT pg_try_advisory_xact_lock(hashtext('audit.seal'))")
                .query(Boolean.class).single();
        if (!mine) return new Sealed(0, 0);
        List<Row> pending = db.sql(WAITING)
                .query((rs, i) -> new Row(rs.getLong(1), // here the row's number is its event_no
                        rs.getObject(4) != null || rs.getString(5) == null ? null : rs.getObject(3, UUID.class),
                        rs.getTimestamp(2).toInstant(), null, null, fields(rs, 5)))
                .list();
        if (pending.isEmpty()) return new Sealed(0, 0);

        record Tail(long chainNo, byte[] hash) {}
        Tail tail = db.sql("SELECT chain_no, hash FROM audit.audit_chain ORDER BY chain_no DESC LIMIT 1")
                .query((rs, i) -> new Tail(rs.getLong(1), rs.getBytes(2)))
                .optional().orElse(new Tail(0, new byte[32]));
        long chainNo = tail.chainNo();
        byte[] previous = tail.hash();
        List<Object[]> links = new ArrayList<>(pending.size());
        List<Object[]> done = new ArrayList<>(pending.size());
        Timestamp now = Timestamp.from(clock.instant());
        Set<UUID> seen = new HashSet<>();
        for (Row row : pending) {
            done.add(new Object[] {row.chainNo()});
            // Already sealed, queued twice, or no such entry: sealing it would fail and block everything behind it.
            if (row.entryId() == null || !seen.add(row.entryId())) continue;
            byte[] hash = ChainHash.of(key, previous, row.fields());
            chainNo++;
            links.add(new Object[] {chainNo, row.entryId(), Timestamp.from(row.occurredAt()), ChainHash.VERSION,
                    previous, hash, now});
            previous = hash;
        }
        jdbc.batchUpdate("""
                INSERT INTO audit.audit_chain (chain_no, entry_id, occurred_at, version, prev_hash, hash, sealed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", links);
        jdbc.batchUpdate("DELETE FROM audit.audit_pending WHERE event_no = ?", done);
        if (links.size() < pending.size()) {
            log.warn("Removed {} rows from the sealing queue that could not be sealed", pending.size() - links.size());
        }
        return new Sealed(pending.size(), links.size());
    }

    private static List<String> fields(java.sql.ResultSet rs, int first) throws java.sql.SQLException {
        List<String> list = new ArrayList<>(FIELDS);
        for (int i = 0; i < FIELDS; i++) list.add(rs.getString(first + i));
        return list;
    }

    /** Keeps a copy of the chain tail outside the table it protects. */
    @Scheduled(cron = "0 30 * * * *") // hourly
    @Transactional
    public void anchor() {
        Optional<String> tail = db.sql("SELECT chain_no, hash FROM audit.audit_chain ORDER BY chain_no DESC LIMIT 1")
                .query((rs, i) -> rs.getLong(1) + " " + HexFormat.of().formatHex(rs.getBytes(2)))
                .optional();
        if (tail.isEmpty()) return;
        String line = tail.get();
        try {
            // shortcut: a local file; production needs storage that cannot be overwritten.
            Files.writeString(anchorFile, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String[] parts = line.split(" ");
        db.sql("INSERT INTO audit.audit_anchor (anchored_at, chain_no, hash, location) VALUES (?, ?, ?, ?)")
                .params(Timestamp.from(clock.instant()), Long.parseLong(parts[0]),
                        HexFormat.of().parseHex(parts[1]), anchorFile.toString())
                .update();
    }

    @Scheduled(cron = "0 0 1 * * SUN")
    public Check verify() {
        return run(0, null);
    }

    /** Weeknights: only rows added since the last good check, and loose entries dated in the last week. */
    @Scheduled(cron = "0 0 1 * * MON-SAT")
    public Check verifyRecent() {
        Check last = lastCheck();
        if (last == null || !last.ok()) return verify(); // a failure stays shown until a full check passes
        return run(last.checkedThrough(), clock.instant().minus(Duration.ofDays(7)));
    }

    private Check run(long from, Instant looseSince) {
        Check result;
        try {
            result = check(from, looseSince);
        } catch (RuntimeException e) {
            log.error("The audit chain check could not run", e);
            result = broken(0, null, "The check could not run: " + e.getClass().getSimpleName());
        }
        if (!result.ok()) log.error("AUDIT CHAIN BROKEN at {}: {}", result.brokenAt(), result.problem());
        db.sql("INSERT INTO audit.audit_check (checked_at, ok, checked_through, broken_at, problem, mac) "
                + "VALUES (?, ?, ?, ?, ?, ?)")
                .params(Arrays.asList(Timestamp.from(result.checkedAt()), result.ok(), result.checkedThrough(),
                        result.brokenAt(), result.problem(), signature(result)))
                .update();
        return result;
    }

    private Check check(long from, Instant looseSince) {
        long last = from;
        byte[] previous = new byte[32];
        if (from > 0) {
            Optional<byte[]> start = db.sql("SELECT hash FROM audit.audit_chain WHERE chain_no = ?").param(from)
                    .query((rs, i) -> rs.getBytes(1)).optional();
            if (start.isEmpty()) return broken(0, from, "A chain row is missing");
            previous = start.get();
        }
        while (true) {
            List<Row> rows = db.sql("SELECT c.chain_no, c.prev_hash, c.hash, " + COLUMNS + " " + """
                     FROM audit.audit_chain c
                     LEFT JOIN audit.audit_entry e ON e.entry_id = c.entry_id AND e.occurred_at = c.occurred_at
                     WHERE c.chain_no > ? ORDER BY c.chain_no LIMIT\s""" + BATCH)
                    .param(last)
                    .query((rs, i) -> new Row(rs.getLong(1), null, null, rs.getBytes(2), rs.getBytes(3), fields(rs, 4)))
                    .list();
            if (rows.isEmpty()) break;
            for (Row row : rows) {
                if (row.chainNo() != last + 1) return broken(last, last + 1, "A chain row is missing");
                if (row.fields().get(0) == null) return broken(last, row.chainNo(), "The entry was removed");
                if (!java.util.Arrays.equals(previous, row.previous())
                        || !java.util.Arrays.equals(ChainHash.of(key, previous, row.fields()), row.hash())) {
                    return broken(last, row.chainNo(), "The entry was changed");
                }
                last = row.chainNo();
                previous = row.hash();
            }
        }
        // The anchors noted in the database must match the chain, and their copy outside it must still be there.
        Optional<Long> lost = db.sql("""
                SELECT a.chain_no FROM audit.audit_anchor a WHERE NOT EXISTS (
                  SELECT 1 FROM audit.audit_chain c WHERE c.chain_no = a.chain_no AND c.hash = a.hash)
                ORDER BY a.chain_no LIMIT 1""").query(Long.class).optional();
        if (lost.isPresent()) return broken(last, lost.get(), "An anchored row is missing or was rebuilt");
        // Read the notes before the file: anchor() writes the file first, so a running anchor cannot look like a loss.
        List<String> noted = db.sql("SELECT chain_no, hash FROM audit.audit_anchor WHERE location = ?")
                .param(anchorFile.toString())
                .query((rs, i) -> rs.getLong(1) + " " + HexFormat.of().formatHex(rs.getBytes(2))).list();
        try {
            List<String> lines = new ArrayList<>();
            if (Files.exists(anchorFile)) lines = Files.readAllLines(anchorFile);
            if (!new HashSet<>(lines).containsAll(noted)) {
                return broken(last, null, "The anchor file is missing or has been shortened");
            }
            for (String line : lines) {
                String[] p = line.split(" ");
                long no = Long.parseLong(p[0]);
                boolean present = db.sql("SELECT count(*) FROM audit.audit_chain WHERE chain_no = ? AND hash = ?")
                        .params(no, HexFormat.of().parseHex(p[1])).query(Long.class).single() == 1;
                if (!present) return broken(last, no, "An anchored row is missing or was rebuilt");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // One statement, so an entry moving from the queue to the chain meanwhile is not reported.
        long outside = db.sql("""
                SELECT count(*) FROM audit.audit_entry e
                WHERE NOT EXISTS (SELECT 1 FROM audit.audit_chain c
                                  WHERE c.entry_id = e.entry_id AND c.occurred_at = e.occurred_at)
                  AND NOT EXISTS (SELECT 1 FROM audit.audit_pending p
                                  WHERE p.entry_id = e.entry_id AND p.occurred_at = e.occurred_at)
                  AND (?::timestamptz IS NULL OR e.occurred_at >= ?::timestamptz)""")
                .params(Arrays.asList(looseSince == null ? null : Timestamp.from(looseSince),
                        looseSince == null ? null : Timestamp.from(looseSince)))
                .query(Long.class).single();
        if (outside > 0) {
            return broken(last, null, outside + " entries are outside the chain: "
                    + "added directly, or removed from the sealing queue");
        }
        return new Check(now(), true, last, null, null);
    }

    private Check broken(long through, Long at, String problem) {
        return new Check(now(), false, through, at, problem);
    }

    /** To the microsecond, as the database keeps it, so the signature still matches when read back. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private byte[] signature(Check c) {
        return ChainHash.of(key, "audit_check".getBytes(StandardCharsets.US_ASCII), Arrays.asList(
                c.checkedAt().toString(), String.valueOf(c.ok()), String.valueOf(c.checkedThrough()),
                String.valueOf(c.brokenAt()), c.problem()));
    }

    /**
     * The newest result this service signed. Rows written by anyone else are passed over, and ordering by the
     * signed time means an old result written again does not become the newest.
     */
    public Check lastCheck() {
        Optional<Check> newest = db.sql("SELECT checked_at, ok, checked_through, broken_at, problem, mac FROM audit.audit_check "
                        + "ORDER BY checked_at DESC, check_no DESC")
                .query(rs -> {
                    while (rs.next()) {
                        Check check = new Check(rs.getTimestamp(1).toInstant(), rs.getBoolean(2), rs.getLong(3),
                                rs.getObject(4, Long.class), rs.getString(5));
                        if (MessageDigest.isEqual(signature(check), rs.getBytes(6))) return Optional.of(check);
                    }
                    return Optional.<Check>empty(); // the database call may not return null
                });
        return newest.orElse(null);
    }

    public long lastSealed() {
        return db.sql("SELECT coalesce(max(chain_no), 0) FROM audit.audit_chain").query(Long.class).single();
    }

    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (db.sql(LATE).query(Long.class).single() > 0) {
            warnings.add("Entries have waited over 1 minute to be sealed");
        }
        if (db.sql("SELECT count(*) FROM audit.audit_entry_default").query(Long.class).single() > 0) {
            warnings.add("The default partition has rows; add monthly partitions");
        }
        Check check = lastCheck();
        if (check != null && !check.ok()) warnings.add("The last chain check failed: " + check.problem());
        long refused = db.sql("""
                SELECT count(*) FROM audit.audit_refused r
                WHERE NOT EXISTS (SELECT 1 FROM audit.audit_entry_id i WHERE i.entry_id = r.entry_id)""")
                .query(Long.class).single();
        if (refused > 0) warnings.add(refused + " entries were refused and are still waiting to be delivered");
        return warnings;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    void warn() {
        for (String warning : warnings()) log.warn(warning);
    }
}
