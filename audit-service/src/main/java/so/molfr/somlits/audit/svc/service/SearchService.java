package so.molfr.somlits.audit.svc.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.audit.svc.exception.AuditException;
import so.molfr.somlits.audit.svc.model.AuditEntry;
import so.molfr.somlits.audit.svc.model.AuditEntryDetail;
import so.molfr.somlits.audit.svc.model.AuditPage;
import so.molfr.somlits.audit.svc.model.AuditQuery;
import so.molfr.somlits.audit.svc.model.SearchCursor;
import so.molfr.somlits.audit.svc.model.SearchRow;
import so.molfr.somlits.audit.svc.repository.SearchRepository;

/** Reading the trail is itself audited; if that entry cannot be saved, no data is returned. */
@Service
public class SearchService {
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    private static final int MAX_DAYS = 31;

    private final SearchRepository repository;
    private final AuditClient audit;
    private final ObjectMapper json;

    public SearchService(SearchRepository repository, AuditClient audit, ObjectMapper json) {
        this.repository = repository;
        this.audit = audit;
        this.json = json;
    }

    @Transactional
    public AuditPage search(AuditQuery query) {
        checkRange(query);
        refusePersonalNumbers(query);
        int limit = DEFAULT_LIMIT;
        if (query.getLimit() != null) {
            limit = Math.max(1, Math.min(MAX_LIMIT, query.getLimit()));
        }
        SearchCursor cursor = readCursor(query.getCursor());

        // One row more than asked for, to know whether there is another page.
        List<SearchRow> rows = repository.search(query, cursor, limit + 1);
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            SearchRow last = rows.get(rows.size() - 1);
            long micros = ChronoUnit.MICROS.between(Instant.EPOCH, last.getEntry().getOccurredAt());
            next = micros + "_" + last.getEventNo();
        }

        recordSearch(query);
        List<AuditEntry> entries = new ArrayList<>();
        for (SearchRow row : rows) {
            entries.add(row.getEntry());
        }
        return new AuditPage(entries, next);
    }

    @Transactional
    public AuditEntryDetail one(UUID id) {
        AuditEntryDetail detail = repository.findById(id);
        if (detail == null) {
            throw new AuditException("NOT_FOUND", 404, "No such entry");
        }
        audit.record(AuditEvent.of("VIEW").record("AUDIT_ENTRY", id).build());
        return detail;
    }

    private void checkRange(AuditQuery query) {
        if (query.getRecordId() != null) {
            return;
        }
        boolean dated = query.getFrom() != null && query.getTo() != null;
        if (!dated || ChronoUnit.DAYS.between(query.getFrom(), query.getTo()) > MAX_DAYS) {
            throw new AuditException("BAD_RANGE", 422, "Give from and to, at most 31 days apart, or a recordId");
        }
    }

    /** What was searched for is kept in the trail for good. */
    private void refusePersonalNumbers(AuditQuery query) {
        // shortcut: refuses any bare 8-14 digit value; allow it if a record type ever uses such IDs.
        String[] values = {query.getRecordType(), query.getRecordId(), query.getAction(), query.getDistrict()};
        for (String value : values) {
            if (value != null && PersonalData.looksLikeNumber(value)) {
                throw new AuditException("PERSONAL_DATA", 422, "Do not search by a phone or ID number");
            }
        }
    }

    /** A cursor is "microseconds_eventNo"; null means the first page. */
    private SearchCursor readCursor(String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            String[] parts = cursor.split("_");
            Instant occurredAt = Instant.EPOCH.plus(Long.parseLong(parts[0]), ChronoUnit.MICROS);
            return new SearchCursor(Timestamp.from(occurredAt), Long.parseLong(parts[1]));
        } catch (RuntimeException e) {
            throw new AuditException("BAD_CURSOR", 422, "Unknown cursor");
        }
    }

    private void recordSearch(AuditQuery query) {
        String searched = query.getRecordId();
        if (searched == null) {
            searched = query.getFrom() + ".." + query.getTo();
        }
        audit.record(AuditEvent.of("VIEW").record("AUDIT_TRAIL", searched).change(null, filters(query)).build());
    }

    /** Who or what was looked for, as JSON; filters that were not used are left out. */
    private String filters(AuditQuery query) {
        Map<String, String> used = new LinkedHashMap<>();
        putIfGiven(used, "from", query.getFrom());
        putIfGiven(used, "to", query.getTo());
        putIfGiven(used, "recordType", query.getRecordType());
        putIfGiven(used, "recordId", query.getRecordId());
        putIfGiven(used, "actorId", query.getActorId());
        putIfGiven(used, "action", query.getAction());
        putIfGiven(used, "district", query.getDistrict());
        try {
            return json.writeValueAsString(used);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void putIfGiven(Map<String, String> used, String name, Object value) {
        if (value != null) {
            used.put(name, value.toString());
        }
    }
}
