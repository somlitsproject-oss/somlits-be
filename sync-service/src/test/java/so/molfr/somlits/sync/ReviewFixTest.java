package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.sync.service.WorkerService;

/** Findings of the code and security reviews. */
@ExtendWith(OutputCaptureExtension.class)
class ReviewFixTest extends SyncTestBase {
    @Autowired WorkerService workers;
    @MockitoSpyBean Management deviceManagement;
    @MockitoSpyBean Owners modules;

    private String status(UUID syncId) {
        return admin.queryForObject("SELECT status FROM sync.receipt WHERE sync_id = ?", String.class, syncId);
    }

    private static String receipt(Reply reply, int index, String field) {
        return reply.body().path("receipts").get(index).path(field).asText();
    }

    @Test
    @Req("FR-UR-97")
    void aLostTabletIsBlockedEvenIfTheWipeCallFails() throws Exception {
        Tablet tablet = activeTablet(officer);
        doThrow(new IllegalStateException("Google is down")).when(deviceManagement).lockAndWipe(any());
        assertEquals(200, admin(tablet.number, "lost", Map.of()).status());
        assertEquals("DEVICE_BLOCKED", hello(tablet, 1, 0).code());
        assertEquals(1, audited("SYNC_DEVICE_WIPE_FAILED"));
    }

    @Test
    @Req("FR-UR-17")
    void aTemporaryNumberIsNotUsedTwice() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> first = record(UUID.randomUUID(), "registry.owner");
        first.put("tempNumber", tablet.tmp(1));
        upload(tablet, first);
        workers.run();
        // the app was reinstalled and its counter started again
        Map<String, Object> second = record(UUID.randomUUID(), "registry.owner");
        second.put("tempNumber", tablet.tmp(1));
        assertEquals("TMP_REUSED", receipt(upload(tablet, second), 0, "code"));
        assertEquals("SYNCED", receipt(upload(tablet, first), 0, "status"));
    }

    @Test
    @Req("FR-UR-17")
    void aRefusedRecordMayBeSentAgainWithItsTemporaryNumber() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID bad = UUID.randomUUID();
        owners.answers.put(bad, new OwnerAnswer("REJECTED", null, "X", "x"));
        Map<String, Object> first = record(bad, "registry.owner");
        first.put("tempNumber", tablet.tmp(1));
        upload(tablet, first);
        workers.run();
        Map<String, Object> corrected = record(UUID.randomUUID(), "registry.owner");
        corrected.put("tempNumber", tablet.tmp(1));
        assertEquals("PENDING", receipt(upload(tablet, corrected), 0, "status"));
    }

    @Test
    @Req("US-SYN-03")
    void oneRecordTheModuleCannotTakeDoesNotBlockTheOthers() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID bad = UUID.randomUUID();
        UUID good = UUID.randomUUID();
        doThrow(new IllegalStateException("500")).when(modules)
                .deliver(any(), argThat((Delivery d) -> d != null && d.getSyncId().equals(bad)));
        Map<String, Object> first = record(bad, "registry.owner");
        first.put("capturedAt", NOW.minusSeconds(7200).toString());
        upload(tablet, first, record(good, "registry.owner"));
        for (int i = 0; i < 3; i++) {
            workers.run();
            later(Duration.ofHours(2));
        }
        assertEquals("SYNCED", status(good));
        assertEquals("PENDING", status(bad));
    }

    @Test
    @Req("FR-UR-88")
    void anOfficerWithNoRoleInTheDistrictCannotUseTheTablet() throws Exception {
        for (Staff person : List.of(users.add(null, Scope.NATIONAL, clock.instant()),
                users.add("R03", Scope.district("0704"), clock.instant()))) {
            Tablet tablet = new Tablet();
            tablet.number = addTablet("S-" + person.id());
            tablet.officer = person;
            tablet.keys = newKeys();
            admin(tablet.number, "enrol", Map.of());
            assign(tablet.number, person, "0703");
            assertEquals("OUT_OF_AREA", registerKey(tablet.number, person, tablet.keys).code());
        }
    }

    @Test
    @Req("FR-UR-88")
    void aRoleTakenAwayStopsTheTabletAtOnce() throws Exception {
        Tablet tablet = activeTablet(officer);
        users.change(officer.id(), null, Scope.NATIONAL);
        assertEquals("OUT_OF_AREA", fromTablet(tablet, "GET", "/v1/sync/pack/registry", null).code());
        assertEquals("OUT_OF_AREA", upload(tablet, record(UUID.randomUUID(), "registry.owner")).code());
        users.change(officer.id(), "R03", Scope.district("0703"));
        assertEquals(200, hello(tablet, 1, 0).status());
    }

    @Test
    @Req("US-SYN-01")
    void anOversizedBodyIsRefusedBeforeTheTabletIsChecked() throws Exception {
        Tablet tablet = activeTablet(officer);
        tablet.keys = newKeys(); // the signature would fail, if it were looked at
        Map<String, Object> huge = Map.of("note", "x".repeat(3_200_000));
        assertEquals("TOO_LARGE", fromTablet(tablet, "POST", "/v1/sync/batches", huge).code());
        assertEquals("TOO_LARGE",
                fromTablet(tablet, "POST", "/v1/sync/hello", Map.of("note", "x".repeat(20_000))).code());
    }

    @Test
    @Req("BR-OFF-01")
    void anImpossibleCaptureTimeRefusesOnlyItsRecord() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> bad = record(UUID.randomUUID(), "registry.owner");
        bad.put("capturedAt", "+999999-01-01T00:00:00Z");
        Reply reply = upload(tablet, bad, record(UUID.randomUUID(), "registry.owner"));
        assertEquals(200, reply.status(), String.valueOf(reply.body()));
        assertEquals("BAD_VALUE", receipt(reply, 0, "code"));
        assertEquals("PENDING", receipt(reply, 1, "status"));
    }

    @Test
    @Req("NFR-23")
    void anotherModulesErrorTextStaysOutOfTheLogs(CapturedOutput output) throws Exception {
        Tablet tablet = activeTablet(officer);
        IllegalStateException failure = new IllegalStateException("Phone +252615550009 is already registered");
        doThrow(failure).when(modules).deliver(any(), any());
        doThrow(failure).when(modules).changes(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
        upload(tablet, record(UUID.randomUUID(), "registry.owner"));
        workers.run();
        assertEquals("MODULE_UNAVAILABLE", fromTablet(tablet, "GET", "/v1/sync/pack/registry", null).code());
        assertFalse(output.getAll().contains("+252615550009"));
        assertTrue(output.getAll().contains("IllegalStateException"));
    }

    @Test
    @Req("FR-UR-96")
    void theNextOfficerDoesNotSeeTheLastOnesResults() throws Exception {
        Tablet tablet = activeTablet(officer);
        upload(tablet, record(UUID.randomUUID(), "registry.owner"));
        workers.run();
        assertEquals(1, fromTablet(tablet, "GET", "/v1/sync/results", null).body().path("items").size());
        handOver(tablet, users.add("R03", Scope.district("0703"), clock.instant()));
        assertEquals(0, fromTablet(tablet, "GET", "/v1/sync/results", null).body().path("items").size());
    }

    @Test
    @Req("DEV-11")
    void anUnsentRecordKeepsTheOfficerWhoCapturedIt() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> unsent = record(UUID.randomUUID(), "registry.owner");
        Staff next = users.add("R03", Scope.district("0703"), clock.instant());
        handOver(tablet, next);
        assertEquals("PENDING", receipt(upload(tablet, unsent), 0, "status"));
        workers.run();
        Delivery delivery = owners.delivered.get(0);
        assertEquals(officer.id(), delivery.getOfficerId());
        assertEquals("0703", delivery.getDistrict());
        assertEquals("UPLOADED_BY_ANOTHER", delivery.getFlags());
        // the officer who sent it gets the result, so the tablet can let the record go
        assertEquals(1, fromTablet(tablet, "GET", "/v1/sync/results", null).body().path("items").size());
    }

    @Test
    @Req("DEV-11")
    void aRecordMustNameAnOfficerWhoHasHeldTheTablet() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> stranger = record(UUID.randomUUID(), "registry.owner");
        stranger.put("officerId", UUID.randomUUID().toString());
        Map<String, Object> nobody = record(UUID.randomUUID(), "registry.owner");
        nobody.remove("officerId");
        Reply reply = upload(tablet, stranger, nobody);
        assertEquals("UNKNOWN_OFFICER", receipt(reply, 0, "code"));
        assertEquals("BAD_VALUE", receipt(reply, 1, "code"));
    }
}
