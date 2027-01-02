package so.molfr.somlits.audit.svc.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.audit.svc.model.AuditEntry;
import so.molfr.somlits.audit.svc.model.AuditEntryDetail;
import so.molfr.somlits.audit.svc.model.AuditQuery;
import so.molfr.somlits.audit.svc.model.SearchCursor;
import so.molfr.somlits.audit.svc.model.SearchRow;

/** Reading the trail. */
@Repository
public class SearchRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public SearchRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Newest first. A condition is added only for the filters that were given; cursor may be null. */
    public List<SearchRow> search(AuditQuery query, SearchCursor cursor, int maxRows) {
        StringBuilder sql = new StringBuilder("SELECT * FROM audit.audit_entry WHERE true");
        Map<String, Object> params = new HashMap<>();
        if (query.getFrom() != null) {
            sql.append(" AND occurred_at >= :from");
            params.put("from", startOfDay(query.getFrom()));
        }
        if (query.getTo() != null) {
            sql.append(" AND occurred_at < :to");
            params.put("to", startOfDay(query.getTo().plusDays(1)));
        }
        if (query.getRecordType() != null) {
            sql.append(" AND record_type = :type");
            params.put("type", query.getRecordType());
        }
        if (query.getRecordId() != null) {
            sql.append(" AND record_id = :record");
            params.put("record", query.getRecordId());
        }
        if (query.getActorId() != null) {
            sql.append(" AND actor_id = :actor");
            params.put("actor", query.getActorId());
        }
        if (query.getAction() != null) {
            sql.append(" AND action = :action");
            params.put("action", query.getAction());
        }
        if (query.getDistrict() != null) {
            sql.append(" AND district_code = :district");
            params.put("district", query.getDistrict());
        }
        if (cursor != null) {
            sql.append(" AND (occurred_at, event_no) < (:at, :no)");
            params.put("at", cursor.getOccurredAt());
            params.put("no", cursor.getEventNo());
        }
        sql.append(" ORDER BY occurred_at DESC, event_no DESC LIMIT ").append(maxRows);
        return jdbc.query(sql.toString(), params, new SearchRowMapper());
    }

    /** Returns null when there is no such entry. */
    public AuditEntryDetail findById(UUID id) {
        List<AuditEntryDetail> found = jdbc.query(
                "SELECT e.*, c.chain_no FROM audit.audit_entry e "
                + "LEFT JOIN audit.audit_chain c ON c.entry_id = e.entry_id WHERE e.entry_id = :id",
                Map.of("id", id), new DetailMapper());
        if (found.isEmpty()) {
            return null;
        }
        return found.get(0);
    }

    private static Timestamp startOfDay(LocalDate day) {
        return Timestamp.from(day.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    /** Turns one database row into an AuditEntry. */
    private static AuditEntry toEntry(ResultSet rs) throws SQLException {
        Instant occurredAt = rs.getTimestamp("occurred_at").toInstant();
        int shortYear = occurredAt.atZone(ZoneOffset.UTC).getYear() % 100;
        String eventNo = "AUD-" + shortYear + "-" + rs.getLong("event_no");
        return new AuditEntry(rs.getObject("entry_id", UUID.class), eventNo, occurredAt,
                rs.getString("action"), rs.getString("outcome"), rs.getObject("actor_id", UUID.class),
                rs.getString("actor_label"), rs.getString("actor_role"), rs.getString("channel"),
                rs.getString("device_id"), toDouble(rs.getBigDecimal("latitude")),
                toDouble(rs.getBigDecimal("longitude")), rs.getString("district_code"), rs.getString("record_type"),
                rs.getString("record_id"));
    }

    private static Double toDouble(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.doubleValue();
    }

    private static class SearchRowMapper implements RowMapper<SearchRow> {
        @Override
        public SearchRow mapRow(ResultSet rs, int rowNumber) throws SQLException {
            return new SearchRow(toEntry(rs), rs.getLong("event_no"));
        }
    }

    private static class DetailMapper implements RowMapper<AuditEntryDetail> {
        @Override
        public AuditEntryDetail mapRow(ResultSet rs, int rowNumber) throws SQLException {
            return new AuditEntryDetail(toEntry(rs), rs.getString("ip_address"), rs.getString("old_value"),
                    rs.getString("new_value"), rs.getString("reason"), rs.getString("correlation_id"),
                    rs.getObject("chain_no", Long.class));
        }
    }
}
