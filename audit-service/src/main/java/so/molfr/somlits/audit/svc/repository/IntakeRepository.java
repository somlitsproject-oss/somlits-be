package so.molfr.somlits.audit.svc.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.audit.AuditEvent;

/** Writing entries into the trail. */
@Repository
public class IntakeRepository {
    private final JdbcTemplate jdbc;

    public IntakeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns false when an entry with this id was saved before. */
    public boolean claimEntryId(UUID entryId) {
        int rows = jdbc.update("INSERT INTO audit.audit_entry_id (entry_id) VALUES (?) ON CONFLICT DO NOTHING",
                entryId);
        return rows > 0;
    }

    public long nextEventNo() {
        return jdbc.queryForObject("SELECT nextval('audit.event_no')", Long.class);
    }

    public void insertEntry(long eventNo, AuditEvent event) {
        jdbc.update("INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, action, outcome, actor_id, "
                + "actor_label, actor_role, channel, device_id, ip_address, latitude, longitude, district_code, "
                + "record_type, record_id, old_value, new_value, reason, correlation_id) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                event.entryId(), eventNo, Timestamp.from(event.occurredAt()), event.action(), event.outcome().name(),
                event.actorId(), event.actorLabel(), event.actorRole(), event.channel(), event.deviceId(),
                event.ipAddress(), coordinate(event.latitude(), 90), coordinate(event.longitude(), 180),
                event.districtCode(), event.recordType(), event.recordId(), event.oldValue(), event.newValue(),
                event.reason(), event.correlationId());
    }

    /** Puts the entry in the queue to be sealed into the hash chain. */
    public void insertPending(long eventNo, AuditEvent event) {
        jdbc.update("INSERT INTO audit.audit_pending (event_no, entry_id, occurred_at) VALUES (?, ?, ?)",
                eventNo, event.entryId(), Timestamp.from(event.occurredAt()));
    }

    public void insertRefused(UUID entryId, String problem) {
        jdbc.update("INSERT INTO audit.audit_refused (entry_id, problem) VALUES (?, ?) ON CONFLICT DO NOTHING",
                entryId, problem);
    }

    /** Entries refused and never delivered since. */
    public long countStillRefused() {
        return jdbc.queryForObject("SELECT count(*) FROM audit.audit_refused r "
                + "WHERE NOT EXISTS (SELECT 1 FROM audit.audit_entry_id i WHERE i.entry_id = r.entry_id)", Long.class);
    }

    public long countInDefaultPartition() {
        return jdbc.queryForObject("SELECT count(*) FROM audit.audit_entry_default", Long.class);
    }

    /** Creates the monthly partitions up to this date. */
    public void ensurePartitions(LocalDate until) {
        jdbc.queryForObject("SELECT audit.ensure_partitions(?)", Integer.class, until);
    }

    /** An impossible position is dropped, not the entry. */
    private static BigDecimal coordinate(Double value, int max) {
        // "!(... <= max)" is also true for NaN.
        if (value == null || !(Math.abs(value) <= max)) {
            return null;
        }
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
