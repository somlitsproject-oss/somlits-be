package so.molfr.somlits.audit.svc.service;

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
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.audit.svc.model.ChainCheck;
import so.molfr.somlits.audit.svc.model.ChainRow;
import so.molfr.somlits.audit.svc.model.ChainTail;
import so.molfr.somlits.audit.svc.model.PendingEntry;
import so.molfr.somlits.audit.svc.model.SignedCheck;
import so.molfr.somlits.audit.svc.repository.ChainRepository;
import so.molfr.somlits.audit.svc.repository.IntakeRepository;
import so.molfr.somlits.audit.svc.util.ChainHash;

/** Seals saved entries into the hash chain, anchors the tail and checks the chain. */
@Service
public class ChainService {
    private static final Logger log = LoggerFactory.getLogger(ChainService.class);
    private static final int ROUNDS = 40; // so one run cannot hold the scheduler for ever

    private final ChainRepository repository;
    private final IntakeRepository intakeRepository;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Path anchorFile;
    private final byte[] key;

    public ChainService(ChainRepository repository, IntakeRepository intakeRepository,
                        PlatformTransactionManager transactions, Clock clock,
                        @Value("${somlits.audit.anchor-file:audit-anchor.log}") Path anchorFile,
                        @Value("${somlits.audit.chain-key}") String chainKey) {
        if (chainKey.length() < 32) {
            throw new IllegalStateException("somlits.audit.chain-key needs 32 characters");
        }
        this.key = chainKey.getBytes(StandardCharsets.UTF_8);
        this.repository = repository;
        this.intakeRepository = intakeRepository;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
        this.anchorFile = anchorFile;
    }

    // ---------- sealing ----------

    /** One sealer at a time, even with several copies of the app. Returns how many entries were chained. */
    @Scheduled(fixedDelayString = "${somlits.audit.seal-delay:PT5S}", initialDelayString = "${somlits.audit.seal-delay:PT5S}")
    public int seal() {
        int total = 0;
        for (int round = 0; round < ROUNDS; round++) {
            // Each batch is its own transaction. It returns {entries taken, entries chained}.
            int[] batch = tx.execute(status -> sealBatch());
            int taken = batch[0];
            total += batch[1];
            if (taken < ChainRepository.BATCH) {
                break;
            }
        }
        return total;
    }

    private int[] sealBatch() {
        if (!repository.tryLockSealing()) {
            return new int[] {0, 0};
        }
        List<PendingEntry> pending = repository.findWaiting();
        if (pending.isEmpty()) {
            return new int[] {0, 0};
        }

        ChainTail tail = repository.findTail();
        long chainNo = tail.getChainNo();
        byte[] previous = tail.getHash();
        List<Object[]> links = new ArrayList<>(pending.size());
        List<Object[]> done = new ArrayList<>(pending.size());
        Timestamp now = Timestamp.from(clock.instant());
        Set<UUID> seen = new HashSet<>();
        for (PendingEntry entry : pending) {
            done.add(new Object[] {entry.getEventNo()});
            // Already sealed, queued twice, or no such entry: sealing it would fail and block everything behind it.
            if (entry.getEntryId() == null || !seen.add(entry.getEntryId())) {
                continue;
            }
            byte[] hash = ChainHash.of(key, previous, entry.getFields());
            chainNo++;
            links.add(new Object[] {chainNo, entry.getEntryId(), Timestamp.from(entry.getOccurredAt()),
                    ChainHash.VERSION, previous, hash, now});
            previous = hash;
        }
        repository.insertLinks(links);
        repository.deletePending(done);
        if (links.size() < pending.size()) {
            log.warn("Removed {} rows from the sealing queue that could not be sealed", pending.size() - links.size());
        }
        return new int[] {pending.size(), links.size()};
    }

    // ---------- anchoring ----------

    /** Keeps a copy of the chain tail outside the table it protects. */
    @Scheduled(cron = "0 30 * * * *") // hourly
    @Transactional
    public void anchor() {
        ChainTail tail = repository.findTail();
        if (tail.getChainNo() == 0) {
            return; // nothing sealed yet
        }
        try {
            // shortcut: a local file; production needs storage that cannot be overwritten.
            Files.writeString(anchorFile, anchorLine(tail) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        repository.insertAnchor(clock.instant(), tail.getChainNo(), tail.getHash(), anchorFile.toString());
    }

    /** One line of the anchor file: "chainNo hashInHex". */
    private static String anchorLine(ChainTail tail) {
        return tail.getChainNo() + " " + HexFormat.of().formatHex(tail.getHash());
    }

    // ---------- checking ----------

    /** The full check, every Sunday night. */
    @Scheduled(cron = "0 0 1 * * SUN")
    public ChainCheck verify() {
        return runCheck(0, null);
    }

    /** Weeknights: only rows added since the last good check, and loose entries dated in the last week. */
    @Scheduled(cron = "0 0 1 * * MON-SAT")
    public ChainCheck verifyRecent() {
        ChainCheck last = lastCheck();
        if (last == null || !last.isOk()) {
            return verify(); // a failure stays shown until a full check passes
        }
        return runCheck(last.getCheckedThrough(), clock.instant().minus(Duration.ofDays(7)));
    }

    /** Runs a check and stores its signed result. */
    private ChainCheck runCheck(long from, Instant looseSince) {
        ChainCheck result;
        try {
            result = check(from, looseSince);
        } catch (RuntimeException e) {
            log.error("The audit chain check could not run", e);
            result = broken(0, null, "The check could not run: " + e.getClass().getSimpleName());
        }
        if (!result.isOk()) {
            log.error("AUDIT CHAIN BROKEN at {}: {}", result.getBrokenAt(), result.getProblem());
        }
        repository.insertCheck(result, signature(result));
        return result;
    }

    private ChainCheck check(long from, Instant looseSince) {
        ChainCheck rows = checkRows(from);
        if (!rows.isOk()) {
            return rows;
        }
        long last = rows.getCheckedThrough();

        ChainCheck anchors = checkAnchors(last);
        if (anchors != null) {
            return anchors;
        }

        long outside = repository.countOutsideChain(looseSince);
        if (outside > 0) {
            return broken(last, null, outside + " entries are outside the chain: "
                    + "added directly, or removed from the sealing queue");
        }
        return new ChainCheck(now(), true, last, null, null);
    }

    /** Rebuilds the hash of every row after "from". */
    private ChainCheck checkRows(long from) {
        long last = from;
        byte[] previous = new byte[32];
        if (from > 0) {
            previous = repository.findHash(from);
            if (previous == null) {
                return broken(0, from, "A chain row is missing");
            }
        }
        while (true) {
            List<ChainRow> rows = repository.findRowsAfter(last);
            if (rows.isEmpty()) {
                break;
            }
            for (ChainRow row : rows) {
                if (row.getChainNo() != last + 1) {
                    return broken(last, last + 1, "A chain row is missing");
                }
                if (row.getFields().get(0) == null) {
                    return broken(last, row.getChainNo(), "The entry was removed");
                }
                byte[] expected = ChainHash.of(key, previous, row.getFields());
                if (!Arrays.equals(previous, row.getPrevious()) || !Arrays.equals(expected, row.getHash())) {
                    return broken(last, row.getChainNo(), "The entry was changed");
                }
                last = row.getChainNo();
                previous = row.getHash();
            }
        }
        return new ChainCheck(now(), true, last, null, null);
    }

    /**
     * The anchors noted in the database must match the chain, and their copy outside it must still be there.
     * Returns null when all is well.
     */
    private ChainCheck checkAnchors(long checkedThrough) {
        Long lost = repository.findLostAnchor();
        if (lost != null) {
            return broken(checkedThrough, lost, "An anchored row is missing or was rebuilt");
        }
        // Read the notes before the file: anchor() writes the file first, so a running anchor cannot look like a loss.
        List<ChainTail> noted = repository.findAnchors(anchorFile.toString());
        List<String> lines = readAnchorFile();
        Set<String> written = new HashSet<>(lines);
        for (ChainTail anchor : noted) {
            if (!written.contains(anchorLine(anchor))) {
                return broken(checkedThrough, null, "The anchor file is missing or has been shortened");
            }
        }
        for (String line : lines) {
            String[] parts = line.split(" ");
            long chainNo = Long.parseLong(parts[0]);
            if (!repository.isInChain(chainNo, HexFormat.of().parseHex(parts[1]))) {
                return broken(checkedThrough, chainNo, "An anchored row is missing or was rebuilt");
            }
        }
        return null;
    }

    private List<String> readAnchorFile() {
        if (!Files.exists(anchorFile)) {
            return new ArrayList<>();
        }
        try {
            return Files.readAllLines(anchorFile);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ChainCheck broken(long checkedThrough, Long brokenAt, String problem) {
        return new ChainCheck(now(), false, checkedThrough, brokenAt, problem);
    }

    /** To the microsecond, as the database keeps it, so the signature still matches when read back. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** Never change the order or form of these fields: stored results must still match. */
    private byte[] signature(ChainCheck check) {
        byte[] start = "audit_check".getBytes(StandardCharsets.US_ASCII);
        return ChainHash.of(key, start, Arrays.asList(
                check.getCheckedAt().toString(), String.valueOf(check.isOk()),
                String.valueOf(check.getCheckedThrough()), String.valueOf(check.getBrokenAt()), check.getProblem()));
    }

    // ---------- status ----------

    /**
     * The newest result this service signed, or null. Rows written by anyone else are passed over, and
     * ordering by the signed time means an old result written again does not become the newest.
     */
    public ChainCheck lastCheck() {
        for (SignedCheck stored : repository.findChecksNewestFirst()) {
            if (MessageDigest.isEqual(signature(stored.getCheck()), stored.getMac())) {
                return stored.getCheck();
            }
        }
        return null;
    }

    public long lastSealed() {
        return repository.findLastChainNo();
    }

    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (repository.countLate() > 0) {
            warnings.add("Entries have waited over 1 minute to be sealed");
        }
        if (intakeRepository.countInDefaultPartition() > 0) {
            warnings.add("The default partition has rows; add monthly partitions");
        }
        ChainCheck check = lastCheck();
        if (check != null && !check.isOk()) {
            warnings.add("The last chain check failed: " + check.getProblem());
        }
        long refused = intakeRepository.countStillRefused();
        if (refused > 0) {
            warnings.add(refused + " entries were refused and are still waiting to be delivered");
        }
        return warnings;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void logWarnings() {
        for (String warning : warnings()) {
            log.warn(warning);
        }
    }
}
