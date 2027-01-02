package so.molfr.somlits.sync.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.sync.client.OwnerModules;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.sync.model.QueuedRecord;
import so.molfr.somlits.sync.repository.QueueRepository;
import so.molfr.somlits.sync.util.Failures;

/**
 * Hands waiting records to the modules that own them, one tablet at a time: priority records first, then in the
 * order they were captured. A record that refers to a temporary number waits for the permanent one. Several
 * copies of the service can run this; a lease keeps a tablet with one of them.
 */
@Service
public class WorkerService {
    private static final Logger log = LoggerFactory.getLogger(WorkerService.class);
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final Duration FIRST_RETRY = Duration.ofSeconds(30);
    private static final Duration LONGEST_RETRY = Duration.ofHours(1);
    private static final int DEVICES_PER_RUN = 20;
    // shortcut: one tablet's records beyond this wait for the next run; raise if tablets hold more.
    private static final int RECORDS_PER_DEVICE = 1_000;

    private final QueueRepository queue;
    private final OwnerModules owners;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public WorkerService(QueueRepository queue, OwnerModules owners, ObjectMapper json,
                         TransactionTemplate transaction, Clock clock) {
        this.queue = queue;
        this.owners = owners;
        this.json = json;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${somlits.sync.job-delay:PT2S}",
            fixedDelayString = "${somlits.sync.job-delay:PT2S}")
    public void run() {
        Instant now = clock.instant();
        for (String device : queue.claim(now, now.plus(LEASE), DEVICES_PER_RUN)) {
            try {
                process(device, now);
            } catch (RuntimeException e) {
                log.error("Records of {} could not be processed", device, e);
            }
        }
    }

    private void process(String device, Instant claimedAt) {
        List<QueuedRecord> waiting = queue.waiting(device, RECORDS_PER_DEVICE);
        Set<String> down = new HashSet<>();
        boolean any = false;
        boolean progress = true;
        // Go round again while something was decided: it may free a record that was waiting for a number.
        while (progress) {
            progress = false;
            List<QueuedRecord> left = new ArrayList<>();
            for (QueuedRecord record : waiting) {
                if (handOver(device, record, down)) {
                    progress = true;
                    any = true;
                } else {
                    left.add(record);
                }
            }
            waiting = left;
        }
        // A module that is down is left alone for a while, even if others took records.
        close(device, claimedAt, any && down.isEmpty());
    }

    private void close(String device, Instant claimedAt, boolean progressed) {
        transaction.executeWithoutResult(status -> {
            int tries = queue.tries(device);
            if (!queue.hasWaiting(device)) {
                queue.finish(device);
                return;
            }
            Duration wait = Duration.ZERO;
            int next = 0;
            if (!progressed) {
                wait = FIRST_RETRY.multipliedBy(1L << Math.min(tries, 7));
                if (wait.compareTo(LONGEST_RETRY) > 0) {
                    wait = LONGEST_RETRY;
                }
                next = tries + 1;
            }
            queue.later(device, claimedAt, clock.instant().plus(wait), next);
        });
    }

    /** True when the record is now decided. */
    private boolean handOver(String device, QueuedRecord record, Set<String> down) {
        String source = record.getType().substring(0, record.getType().indexOf('.'));
        if (down.contains(source) || !owners.knows(source)) {
            return false;
        }
        JsonNode content = read(record.getBody());
        Map<String, String> resolved = new HashMap<>();
        for (JsonNode ref : content.path("refs")) {
            String tempNumber = ref.asText();
            String permanent = queue.permanentNumber(tempNumber);
            if (permanent == null) {
                // TMP-T0731-000027 was made on TAB-0731.
                if (!queue.refused("TAB-" + tempNumber.substring(5, 9), tempNumber)) {
                    return false;
                }
                decide(device, record, "FAILED", new OwnerAnswer("REJECTED", null, "TMP_NOT_ACCEPTED",
                        "The record that made " + tempNumber + " was not accepted"));
                return true;
            }
            resolved.put(tempNumber, permanent);
        }
        OwnerAnswer answer = deliver(source, device, record, resolved, content);
        String result = resultOf(answer);
        if (result == null) {
            // Leave the module alone for now, and let other records go first next time.
            queue.failed(record.getOrdinal());
            down.add(source);
            return false;
        }
        decide(device, record, result, answer);
        return true;
    }

    private OwnerAnswer deliver(String source, String device, QueuedRecord record, Map<String, String> resolved,
                                JsonNode content) {
        try {
            return owners.deliver(source, new Delivery(device, record.getOfficerId(), record.getDistrict(),
                    record.getSyncId(), record.getType(), record.getCapturedAt(), record.getReceivedAt(),
                    record.getFlags(), record.getTempNumber(), resolved, content));
        } catch (RuntimeException e) {
            log.warn("{} did not take a record from {}: {}", source, device, Failures.describe(e));
            return null;
        }
    }

    /** Null when the module gave no usable answer. */
    private static String resultOf(OwnerAnswer answer) {
        if (answer == null) {
            return null;
        }
        if ("ACCEPTED".equals(answer.getOutcome())) {
            return "SYNCED";
        }
        if ("CONFLICT".equals(answer.getOutcome())) {
            return "CONFLICT";
        }
        if ("REJECTED".equals(answer.getOutcome())) {
            return "FAILED";
        }
        return null;
    }

    private void decide(String device, QueuedRecord record, String result, OwnerAnswer answer) {
        Instant now = clock.instant();
        transaction.executeWithoutResult(status -> {
            if (queue.decide(device, record.getSyncId(), result, answer, now)) {
                if (!result.equals("SYNCED")) {
                    queue.keepRejected(device, record.getSyncId(), record.getBody(), now);
                } else if (record.getTempNumber() != null && answer.getPermanentNumber() != null) {
                    queue.link(record.getTempNumber(), answer.getPermanentNumber(), device, record.getSyncId(), now);
                }
            }
            queue.remove(record.getOrdinal());
        });
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored record cannot be read", e);
        }
    }
}
