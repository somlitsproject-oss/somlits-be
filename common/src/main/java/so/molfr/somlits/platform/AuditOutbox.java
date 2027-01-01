package so.molfr.somlits.platform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditSink;

/**
 * The entry is saved in this service's own database, in the same transaction as the change, and
 * sent afterwards. So a change is never lost from the trail, even while the audit service is down.
 */
@Component
@ConditionalOnProperty(name = "somlits.audit.local", havingValue = "false", matchIfMissing = true)
public class AuditOutbox implements AuditSink {
    private static final Logger log = LoggerFactory.getLogger(AuditOutbox.class);

    private final JdbcClient db;
    private final ObjectMapper json;
    private final RestClient audit;
    private final TransactionTemplate tx;

    AuditOutbox(JdbcClient db, ObjectMapper json, @Value("${somlits.services.audit}") String url,
                @Value("${somlits.internal-key}") String key, PlatformTransactionManager transactions) {
        this.db = db;
        this.json = json;
        this.audit = PlatformConfig.serviceClient(url, key);
        this.tx = new TransactionTemplate(transactions);
    }

    @Override
    public void save(AuditEvent event) {
        try {
            db.sql("INSERT INTO outbox.audit_outbox (entry_id, payload) VALUES (?, ?) ON CONFLICT DO NOTHING")
                    .params(event.entryId(), json.writeValueAsString(event)).update();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final int BATCH = 200;
    private static final int ROUNDS = 25; // 5,000 entries a run, so the scheduler thread is soon free again

    private record Waiting(UUID id, String payload) {}
    private record Taken(List<UUID> refused) {}
    private record Round(int sent, boolean more) {}

    /** Sending an entry twice is harmless: the audit service keeps one row per entry ID. */
    @Scheduled(fixedDelayString = "${somlits.audit.relay-delay:PT2S}",
            initialDelayString = "${somlits.audit.relay-delay:PT2S}")
    public int relay() {
        int sent = 0;
        for (int i = 0; i < ROUNDS; i++) {
            Round round = tx.execute(status -> sendBatch());
            sent += round.sent();
            if (!round.more()) break;
        }
        return sent;
    }

    private Round sendBatch() {
        List<Waiting> waiting = db.sql("""
                SELECT entry_id, payload FROM outbox.audit_outbox ORDER BY created_at LIMIT ?
                FOR UPDATE SKIP LOCKED""")
                .param(BATCH)
                .query((rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (waiting.isEmpty()) return new Round(0, false);
        StringJoiner body = new StringJoiner(",", "[", "]");
        for (Waiting entry : waiting) body.add(entry.payload());
        Taken taken;
        try {
            taken = audit.post().uri("/internal/audit/batch").contentType(MediaType.APPLICATION_JSON)
                    .body(body.toString())
                    .retrieve().body(Taken.class);
        } catch (RestClientResponseException e) {
            // Gateway errors mean nobody is there. Anything else may be one bad entry: find it one by one.
            int status = e.getStatusCode().value();
            return status >= 502 && status <= 504 ? unreachable(waiting.size())
                    : new Round(sendOneByOne(waiting), false);
        } catch (RestClientException e) {
            return unreachable(waiting.size());
        }
        // Only a clear answer lets an entry be deleted.
        if (taken == null || taken.refused() == null) return new Round(sendOneByOne(waiting), false);
        int sent = 0;
        for (Waiting w : waiting) {
            if (taken.refused().contains(w.id())) {
                keep(w.id());
                log.error("Audit service refused entry {}; it stays in the outbox", w.id());
            } else {
                delete(w.id());
                sent++;
            }
        }
        return new Round(sent, waiting.size() == BATCH && sent > 0);
    }

    private Round unreachable(int waiting) {
        log.warn("Audit service unreachable; at least {} entries wait", waiting);
        return new Round(0, false);
    }

    private int sendOneByOne(List<Waiting> waiting) {
        int sent = 0;
        for (Waiting w : waiting) {
            try {
                audit.post().uri("/internal/audit").contentType(MediaType.APPLICATION_JSON).body(w.payload())
                        .retrieve().toBodilessEntity();
                delete(w.id());
                sent++;
            } catch (RestClientResponseException e) {
                keep(w.id());
                log.error("Audit service did not take entry {}; it stays in the outbox", w.id(), e);
            } catch (RestClientException e) {
                unreachable(waiting.size() - sent);
                break;
            }
        }
        return sent;
    }

    private void delete(UUID id) {
        db.sql("DELETE FROM outbox.audit_outbox WHERE entry_id = ?").param(id).update();
    }

    /** To the back of the queue, so entries that keep failing cannot hold up the rest. */
    private void keep(UUID id) {
        db.sql("UPDATE outbox.audit_outbox SET created_at = now() WHERE entry_id = ?").param(id).update();
    }
}
