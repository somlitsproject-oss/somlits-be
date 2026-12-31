package so.molfr.somlits.audit.svc;

import org.junit.jupiter.api.Test;
import so.molfr.somlits.audit.AuditEvent;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuditEventTest {

    @Test
    void shouldBuildValidAuditEvent() {

        AuditEvent event = AuditEvent.of("ANIMAL_CREATED")
                .actor(UUID.randomUUID(), "STAFF001")
                .actorRole("R22")
                .device("WEB", "DEVICE001")
                .record("ANIMAL", "ANM001")
                .build();

        assertEquals("ANIMAL_CREATED", event.action());
        assertEquals(AuditEvent.Outcome.SUCCESS, event.outcome());
        assertEquals("ANIMAL", event.recordType());
        assertEquals("ANM001", event.recordId());
    }

    @Test
    void shouldRejectBlankAction() {

        assertThrows(IllegalArgumentException.class,
                () -> AuditEvent.of(" ").build());
    }

    @Test
    void shouldRejectNullOutcome() {

        assertThrows(IllegalArgumentException.class,
                () -> AuditEvent.of("ANIMAL_CREATED")
                        .outcome(null)
                        .build());
    }

    @Test
    void shouldRejectInvalidGpsCoordinates() {

        assertThrows(IllegalArgumentException.class,
                () -> AuditEvent.of("ANIMAL_CREATED")
                        .gps(100, 200)
                        .build());
    }

    @Test
    void shouldRejectIncompleteGpsCoordinates() {

        assertThrows(IllegalArgumentException.class,
                () -> AuditEvent.of("ANIMAL_CREATED")
                        .gps(10, Double.NaN)
                        .build());
    }

    @Test
    void shouldRejectMissingRecordDetails() {

        assertThrows(IllegalArgumentException.class,
                () -> AuditEvent.of("ANIMAL_CREATED")
                        .record("ANIMAL", null));
    }
}