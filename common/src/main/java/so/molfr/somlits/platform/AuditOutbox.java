package so.molfr.somlits.platform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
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

    AuditOutbox(JdbcClient db, ObjectMapper json, @Value("${somlits.services.audit}") String url,
                @Value("${somlits.internal-key}") String key) {
        this.db = db;
        this.json = json;
        this.audit = PlatformConfig.serviceClient(url, key);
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

    /** Sending an entry twice is harmless: the audit service keeps one row per entry ID. */
    @Scheduled(fixedDelayString = "${somlits.audit.relay-delay:PT2S}",
            initialDelayString = "${somlits.audit.relay-delay:PT2S}")
    @Transactional
    public int relay() {
        record Waiting(UUID id, String payload) {}
        var waiting = db.sql("""
                SELECT entry_id, payload FROM outbox.audit_outbox ORDER BY created_at LIMIT 100
                FOR UPDATE SKIP LOCKED""")
                .query((rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2))).list();
        int sent = 0;
        for (Waiting w : waiting) {
            try {
                audit.post().uri("/internal/audit").contentType(MediaType.APPLICATION_JSON).body(w.payload())
                        .retrieve().toBodilessEntity();
                db.sql("DELETE FROM outbox.audit_outbox WHERE entry_id = ?").param(w.id()).update();
                sent++;
            } catch (RestClientResponseException e) {
                // To the back of the queue, so entries that keep failing cannot hold up the rest.
                db.sql("UPDATE outbox.audit_outbox SET created_at = now() WHERE entry_id = ?").param(w.id()).update();
                log.error("Audit service did not take entry {}; it stays in the outbox", w.id(), e);
            } catch (RestClientException e) {
                log.warn("Audit service unreachable; {} entries wait", waiting.size() - sent);
                break;
            }
        }
        return sent;
    }
}
