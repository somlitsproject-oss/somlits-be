package so.molfr.somlits.audit.svc.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditSink;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.audit.svc.exception.AuditException;
import so.molfr.somlits.audit.svc.repository.IntakeRepository;
import so.molfr.somlits.common.ApiException;

/** Saves entries. Sealing into the hash chain happens later, so writers never queue behind each other. */
@Service
public class IntakeService implements AuditSink {
    private static final Instant EARLIEST = Instant.parse("1900-01-01T00:00:00Z");
    private static final Instant LATEST = Instant.parse("9999-01-01T00:00:00Z");

    private final IntakeRepository repository;

    public IntakeService(IntakeRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void save(AuditEvent event) {
        if (event.entryId() == null || event.occurredAt() == null || event.action() == null
                || event.outcome() == null || event.actorLabel() == null || event.channel() == null
                || event.correlationId() == null) {
            throw new AuditException("BAD_ENTRY", 422, "The audit entry is incomplete");
        }
        // Cleaned before the personal-data check, so a NUL cannot split a phone number to get past it.
        AuditEvent clean = removeNulCharacters(event);
        // Refused here, with a warning; otherwise the database fails and the sender retries for ever.
        if (clean.occurredAt().isBefore(EARLIEST) || clean.occurredAt().isAfter(LATEST)) {
            throw new AuditException("BAD_ENTRY", 422, "The time of the audit entry is impossible");
        }
        checkLengths(clean);
        refusePersonalData(clean);

        if (!repository.claimEntryId(clean.entryId())) {
            return; // the same entry sent twice saves one row
        }
        long eventNo = repository.nextEventNo();
        repository.insertEntry(eventNo, clean);
        repository.insertPending(eventNo, clean);
    }

    /** One commit for the whole batch. Returns the ids that were not taken. */
    @Transactional
    public List<UUID> saveAll(List<AuditEvent> events) {
        List<UUID> rejected = new ArrayList<>();
        for (AuditEvent event : events) {
            try {
                save(event); // refusals are thrown before anything is written
            } catch (ApiException refusal) {
                if (event.entryId() != null) {
                    refused(event.entryId(), refusal.getMessage());
                    rejected.add(event.entryId());
                }
            }
        }
        return rejected;
    }

    /** Only the id and the reason: the refused content may be personal data. */
    public void refused(UUID entryId, String problem) {
        repository.insertRefused(entryId, problem);
    }

    /** A copy of the entry with every text cleaned. */
    private static AuditEvent removeNulCharacters(AuditEvent event) {
        return new AuditEvent(event.entryId(), event.occurredAt(), clean(event.action()), event.outcome(),
                event.actorId(), clean(event.actorLabel()), clean(event.actorRole()), clean(event.channel()),
                clean(event.deviceId()), clean(event.ipAddress()), event.latitude(), event.longitude(),
                clean(event.districtCode()), clean(event.recordType()), clean(event.recordId()),
                clean(event.oldValue()), clean(event.newValue()), clean(event.reason()),
                clean(event.correlationId()));
    }

    /** PostgreSQL cannot store NUL in text. */
    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        return value.replace("\0", "");
    }

    private static void checkLengths(AuditEvent event) {
        checkLength(100, event.action(), event.channel(), event.districtCode(), event.recordType());
        checkLength(500, event.actorLabel(), event.actorRole(), event.deviceId(), event.ipAddress(),
                event.recordId(), event.correlationId());
        checkLength(20_000, event.oldValue(), event.newValue(), event.reason());
    }

    private static void checkLength(int max, String... values) {
        for (String value : values) {
            if (value != null && value.length() > max) {
                throw new AuditException("BAD_ENTRY", 422, "A value in the audit entry is too long");
            }
        }
    }

    private static void refusePersonalData(AuditEvent event) {
        try {
            PersonalData.refuse(event.oldValue(), event.newValue(), event.reason(), event.recordId(),
                    event.actorLabel(), event.action(), event.actorRole(), event.channel(), event.deviceId(),
                    event.ipAddress(), event.districtCode(), event.recordType());
        } catch (IllegalArgumentException refused) {
            throw new AuditException("PERSONAL_DATA", 422, refused.getMessage());
        }
    }
}
