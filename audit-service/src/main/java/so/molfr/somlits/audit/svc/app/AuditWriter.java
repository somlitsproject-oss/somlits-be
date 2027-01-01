package so.molfr.somlits.audit.svc.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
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
    private static final Instant EARLIEST = Instant.parse("1900-01-01T00:00:00Z");
    private static final Instant LATEST = Instant.parse("9999-01-01T00:00:00Z");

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
                recordId = text(e.recordId()), actorLabel = text(e.actorLabel()), action = text(e.action()),
                actorRole = text(e.actorRole()), channel = text(e.channel()), deviceId = text(e.deviceId()),
                ip = text(e.ipAddress()), district = text(e.districtCode()), recordType = text(e.recordType()),
                correlation = text(e.correlationId());
        // Refused here, with a warning; otherwise the database fails and the sender retries for ever.
        if (e.occurredAt().isBefore(EARLIEST) || e.occurredAt().isAfter(LATEST)) {
            throw new ApiException("BAD_ENTRY", 422, "The time of the audit entry is impossible");
        }
        fits(100, action, channel, district, recordType);
        fits(500, actorLabel, actorRole, deviceId, ip, recordId, correlation);
        fits(20_000, oldValue, newValue, reason);
        try {
            PersonalData.refuse(oldValue, newValue, reason, recordId, actorLabel, action, actorRole, channel,
                    deviceId, ip, district, recordType);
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
                .params(Arrays.asList(e.entryId(), eventNo, Timestamp.from(e.occurredAt()), action, e.outcome().name(),
                        e.actorId(), actorLabel, actorRole, channel, deviceId, ip,
                        coordinate(e.latitude(), 90), coordinate(e.longitude(), 180), district,
                        recordType, recordId, oldValue, newValue, reason, correlation))
                .update();
        db.sql("INSERT INTO audit.audit_pending (event_no, entry_id, occurred_at) VALUES (?, ?, ?)")
                .params(eventNo, e.entryId(), Timestamp.from(e.occurredAt())).update();
    }

    /** One commit for the whole batch. Returns the ids that were not taken. */
    @Transactional
    public List<UUID> saveAll(List<AuditEvent> events) {
        List<UUID> rejected = new ArrayList<>();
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

    private static void fits(int max, String... values) {
        for (String v : values) {
            if (v != null && v.length() > max) {
                throw new ApiException("BAD_ENTRY", 422, "A value in the audit entry is too long");
            }
        }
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
