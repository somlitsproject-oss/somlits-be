package so.molfr.somlits.audit.svc.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.common.ApiException;

/** Reading the trail is itself audited; if that entry cannot be saved, no data is returned. */
@Service
public class SearchEntries {
    public record Query(LocalDate from, LocalDate to, String recordType, String recordId, UUID actorId,
                        String action, String district, String cursor, Integer limit) {}
    public record Entry(UUID entryId, String eventNo, Instant occurredAt, String action, String outcome, UUID actorId,
                        String actorLabel, String actorRole, String channel, String deviceId, Double latitude,
                        Double longitude, String districtCode, String recordType, String recordId) {}
    public record Detail(Entry entry, String ipAddress, String oldValue, String newValue, String reason,
                         String correlationId, Long chainNo) {}
    public record Page(List<Entry> items, String nextCursor) {}

    private final JdbcClient db;
    private final AuditClient audit;

    private final ObjectMapper json;

    SearchEntries(JdbcClient db, AuditClient audit, ObjectMapper json) {
        this.json = json;
        this.db = db;
        this.audit = audit;
    }

    @Transactional
    public Page search(Query q) {
        boolean dated = q.from() != null && q.to() != null;
        if (q.recordId() == null && (!dated || ChronoUnit.DAYS.between(q.from(), q.to()) > 31)) {
            throw new ApiException("BAD_RANGE", 422, "Give from and to, at most 31 days apart, or a recordId");
        }
        // What was searched for is kept in the trail for good.
        // shortcut: refuses any bare 8-14 digit value; allow it if a record type ever uses such IDs.
        for (String v : new String[] {q.recordType(), q.recordId(), q.action(), q.district()}) {
            if (v != null && PersonalData.looksLikeNumber(v)) {
                throw new ApiException("PERSONAL_DATA", 422, "Do not search by a phone or ID number");
            }
        }
        int limit = q.limit() == null ? 50 : Math.max(1, Math.min(200, q.limit()));
        StringBuilder sql = new StringBuilder("SELECT * FROM audit.audit_entry WHERE true");
        Map<String, Object> p = new HashMap<>();
        if (q.from() != null) add(sql, p, " AND occurred_at >= :from", "from", start(q.from()));
        if (q.to() != null) add(sql, p, " AND occurred_at < :to", "to", start(q.to().plusDays(1)));
        if (q.recordType() != null) add(sql, p, " AND record_type = :type", "type", q.recordType());
        if (q.recordId() != null) add(sql, p, " AND record_id = :record", "record", q.recordId());
        if (q.actorId() != null) add(sql, p, " AND actor_id = :actor", "actor", q.actorId());
        if (q.action() != null) add(sql, p, " AND action = :action", "action", q.action());
        if (q.district() != null) add(sql, p, " AND district_code = :district", "district", q.district());
        if (q.cursor() != null) {
            try {
                String[] c = q.cursor().split("_");
                p.put("at", Timestamp.from(Instant.EPOCH.plus(Long.parseLong(c[0]), ChronoUnit.MICROS)));
                p.put("no", Long.parseLong(c[1]));
                sql.append(" AND (occurred_at, event_no) < (:at, :no)");
            } catch (RuntimeException e) {
                throw new ApiException("BAD_CURSOR", 422, "Unknown cursor");
            }
        }
        sql.append(" ORDER BY occurred_at DESC, event_no DESC LIMIT ").append(limit + 1);

        record Row(Entry entry, long eventNo) {}
        List<Row> rows = db.sql(sql.toString()).params(p)
                .query((rs, i) -> new Row(entry(rs), rs.getLong("event_no"))).list();
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        String next = null;
        if (more) {
            Row last = rows.get(rows.size() - 1);
            next = ChronoUnit.MICROS.between(Instant.EPOCH, last.entry().occurredAt()) + "_" + last.eventNo();
        }
        audit.record(AuditEvent.of("VIEW").record("AUDIT_TRAIL",
                q.recordId() != null ? q.recordId() : q.from() + ".." + q.to()).change(null, filters(q)).build());
        List<Entry> entries = new ArrayList<>();
        for (Row row : rows) entries.add(row.entry());
        return new Page(entries, next);
    }

    @Transactional
    public Detail one(UUID id) {
        Detail d = db.sql("""
                SELECT e.*, c.chain_no FROM audit.audit_entry e LEFT JOIN audit.audit_chain c ON c.entry_id = e.entry_id
                WHERE e.entry_id = ?""").param(id)
                .query((rs, i) -> new Detail(entry(rs), rs.getString("ip_address"), rs.getString("old_value"),
                        rs.getString("new_value"), rs.getString("reason"), rs.getString("correlation_id"),
                        rs.getObject("chain_no", Long.class)))
                .optional().orElseThrow(() -> new ApiException("NOT_FOUND", 404, "No such entry"));
        audit.record(AuditEvent.of("VIEW").record("AUDIT_ENTRY", id).build());
        return d;
    }

    /** Who or what was looked for, as JSON; filters that were not used are left out. */
    private String filters(Query q) {
        Map<String, String> used = new LinkedHashMap<>();
        putIfGiven(used, "from", q.from());
        putIfGiven(used, "to", q.to());
        putIfGiven(used, "recordType", q.recordType());
        putIfGiven(used, "recordId", q.recordId());
        putIfGiven(used, "actorId", q.actorId());
        putIfGiven(used, "action", q.action());
        putIfGiven(used, "district", q.district());
        try {
            return json.writeValueAsString(used);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void putIfGiven(Map<String, String> used, String name, Object value) {
        if (value != null) used.put(name, value.toString());
    }

    private static void add(StringBuilder sql, Map<String, Object> params, String clause, String name, Object value) {
        sql.append(clause);
        params.put(name, value);
    }

    private static Timestamp start(LocalDate day) {
        return Timestamp.from(day.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    private static Entry entry(ResultSet rs) throws SQLException {
        Instant at = rs.getTimestamp("occurred_at").toInstant();
        BigDecimal lat = rs.getBigDecimal("latitude");
        BigDecimal lon = rs.getBigDecimal("longitude");
        return new Entry(rs.getObject("entry_id", UUID.class),
                "AUD-" + (at.atZone(ZoneOffset.UTC).getYear() % 100) + "-" + rs.getLong("event_no"), at,
                rs.getString("action"), rs.getString("outcome"), rs.getObject("actor_id", UUID.class),
                rs.getString("actor_label"), rs.getString("actor_role"), rs.getString("channel"),
                rs.getString("device_id"), lat == null ? null : lat.doubleValue(),
                lon == null ? null : lon.doubleValue(), rs.getString("district_code"), rs.getString("record_type"),
                rs.getString("record_id"));
    }
}
