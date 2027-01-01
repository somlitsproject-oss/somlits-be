package so.molfr.somlits.audit.svc.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditSink;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.common.ApiException;

/** Saves entries. Sealing into the hash chain happens later, so writers never queue behind each other. */
@Component
public class AuditWriter implements AuditSink {
    private final JdbcClient db;

    AuditWriter(JdbcClient db) {
        this.db = db;
    }

    @Override
    @Transactional
    public void save(AuditEvent e) {
        if (e.entryId() == null || e.occurredAt() == null || e.action() == null || e.outcome() == null
                || e.actorLabel() == null || e.channel() == null || e.correlationId() == null) {
            throw new ApiException("BAD_ENTRY", 422, "The audit entry is incomplete");
        }
        // Cleaned before the personal-data check, so a NUL cannot split a phone number to get past it.
        String oldValue = text(e.oldValue()), newValue = text(e.newValue()), reason = text(e.reason()),
                recordId = text(e.recordId()), actorLabel = text(e.actorLabel());
        try {
            PersonalData.refuse(oldValue, newValue, reason, recordId, actorLabel);
        } catch (IllegalArgumentException refused) {
            throw new ApiException("PERSONAL_DATA", 422, refused.getMessage());
        }
        if (db.sql("INSERT INTO audit.audit_entry_id (entry_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(e.entryId()).update() == 0) {
            return; // the same entry sent twice saves one row
        }
        long eventNo = db.sql("SELECT nextval('audit.event_no')").query(Long.class).single();
        db.sql("""
                INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, action, outcome, actor_id, actor_label,
                  actor_role, channel, device_id, ip_address, latitude, longitude, district_code, record_type,
                  record_id, old_value, new_value, reason, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(Arrays.asList(e.entryId(), eventNo, Timestamp.from(e.occurredAt()), e.action(), e.outcome().name(),
                        e.actorId(), actorLabel, e.actorRole(), e.channel(), e.deviceId(), e.ipAddress(),
                        coordinate(e.latitude(), 90), coordinate(e.longitude(), 180), text(e.districtCode()),
                        text(e.recordType()), recordId, oldValue, newValue, reason, e.correlationId()))
                .update();
        db.sql("INSERT INTO audit.audit_pending (event_no, entry_id, occurred_at) VALUES (?, ?, ?)")
                .params(eventNo, e.entryId(), Timestamp.from(e.occurredAt())).update();
    }

    /** One commit for the whole batch. Returns the ids that were not taken. */
    @Transactional
    public List<UUID> saveAll(List<AuditEvent> events) {
        var rejected = new ArrayList<UUID>();
        for (AuditEvent e : events) {
            try {
                save(e); // refusals are thrown before anything is written
            } catch (ApiException refusal) {
                if (e.entryId() != null) {
                    refused(e.entryId(), refusal.getMessage());
                    rejected.add(e.entryId());
                }
            }
        }
        return rejected;
    }

    /** Only the id and the reason: the refused content may be personal data. */
    public void refused(UUID entryId, String problem) {
        db.sql("INSERT INTO audit.audit_refused (entry_id, problem) VALUES (?, ?) ON CONFLICT DO NOTHING")
                .params(entryId, problem).update();
    }

    /** PostgreSQL cannot store NUL in text. */
    private static String text(String v) {
        return v == null ? null : v.replace("\0", "");
    }

    /** An impossible position is dropped, not the entry. */
    private static BigDecimal coordinate(Double v, int max) {
        return v == null || !(Math.abs(v) <= max) ? null : BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }
}
