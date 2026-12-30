package so.molfr.somlits.audit.svc.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.util.Arrays;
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
        try {
            PersonalData.refuse(e.oldValue(), e.newValue(), e.reason(), e.recordId(), e.actorLabel());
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
                        e.actorId(), e.actorLabel(), e.actorRole(), e.channel(), e.deviceId(), e.ipAddress(),
                        coordinate(e.latitude()), coordinate(e.longitude()), e.districtCode(), e.recordType(),
                        e.recordId(), e.oldValue(), e.newValue(), e.reason(), e.correlationId()))
                .update();
        db.sql("INSERT INTO audit.audit_pending (event_no, entry_id, occurred_at) VALUES (?, ?, ?)")
                .params(eventNo, e.entryId(), Timestamp.from(e.occurredAt())).update();
    }

    private static BigDecimal coordinate(Double v) {
        return v == null ? null : BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }
}
