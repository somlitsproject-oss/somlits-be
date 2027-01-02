package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.sync.service.MaintenanceService;
import so.molfr.somlits.sync.service.WorkerService;

class WorkerTest extends SyncTestBase {
    @Autowired WorkerService workers;
    @Autowired MaintenanceService maintenance;

    private JsonNode results(Tablet tablet, long after) throws Exception {
        return fromTablet(tablet, "GET", "/v1/sync/results?after=" + after, null).body();
    }

    private String statusOf(UUID syncId) {
        return admin.queryForObject("SELECT status FROM sync.receipt WHERE sync_id = ?", String.class, syncId);
    }

    @Test
    @Req("FR-UR-41")
    void recordsAreHandedToTheirModuleWithWhoAndWhere() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID id = UUID.randomUUID();
        upload(tablet, record(id, "registry.owner"));
        workers.run();
        assertEquals("SYNCED", statusOf(id));
        assertEquals(1, owners.delivered.size());
        assertEquals(officer.id(), owners.delivered.get(0).getOfficerId());
        assertEquals("0703", owners.delivered.get(0).getDistrict());
        assertEquals(tablet.number, owners.delivered.get(0).getDevice());
        assertEquals(0, count("SELECT count(*) FROM sync.queue"));
        assertEquals(0, count("SELECT count(*) FROM sync.work"));
    }

    @Test
    @Req("BR-AID-10")
    void priorityRecordsGoFirstThenCaptureOrder() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> late = record(UUID.randomUUID(), "registry.owner");
        late.put("capturedAt", NOW.minusSeconds(10).toString());
        Map<String, Object> early = record(UUID.randomUUID(), "registry.owner");
        early.put("capturedAt", NOW.minusSeconds(500).toString());
        Map<String, Object> urgent = record(UUID.randomUUID(), "health.report");
        urgent.put("priority", true);
        upload(tablet, late, early, urgent);
        workers.run();
        assertEquals(urgent.get("syncId"), owners.delivered.get(0).getSyncId().toString());
        assertEquals(early.get("syncId"), owners.delivered.get(1).getSyncId().toString());
        assertEquals(late.get("syncId"), owners.delivered.get(2).getSyncId().toString());
    }

    @Test
    @Req("FR-UR-17")
    void aRecordWaitsForTheNumberItDependsOn() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> report = record(UUID.randomUUID(), "health.report");
        report.put("refs", List.of(tablet.tmp(1)));
        report.put("priority", true);
        upload(tablet, report);
        workers.run();
        assertEquals(0, owners.delivered.size());

        Map<String, Object> owner = record(UUID.randomUUID(), "registry.owner");
        owner.put("tempNumber", tablet.tmp(1));
        upload(tablet, owner);
        later(Duration.ofSeconds(1));
        workers.run();
        assertEquals(2, owners.delivered.size());
        assertEquals("NUM-1", owners.delivered.get(1).getResolved().get(tablet.tmp(1)));
        assertEquals(0, count("SELECT count(*) FROM sync.queue"));
    }

    @Test
    @Req("FR-UR-40")
    void theTabletAndOtherModulesLearnThePermanentNumber() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> owner = record(UUID.randomUUID(), "registry.owner");
        owner.put("tempNumber", tablet.tmp(7));
        upload(tablet, owner);
        workers.run();
        JsonNode first = results(tablet, 0);
        JsonNode item = first.path("items").get(0);
        assertEquals("SYNCED", item.path("status").asText());
        assertEquals(tablet.tmp(7), item.path("tempNumber").asText());
        String permanent = item.path("permanentNumber").asText();
        assertEquals(0, results(tablet, first.path("next").asLong()).path("items").size());
        Reply link = call("GET", "/internal/tmp-links/" + tablet.tmp(7), null, null, KEY);
        assertEquals(permanent, link.body().path("permanentNumber").asText());
        assertEquals(404, call("GET", "/internal/tmp-links/" + tablet.tmp(8), null, null, KEY).status());
    }

    @Test
    @Req("FR-UR-42")
    void aRefusedRecordKeepsItsReasonAndContent() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID rejected = UUID.randomUUID();
        UUID clash = UUID.randomUUID();
        owners.answers.put(rejected, new OwnerAnswer("REJECTED", null, "BAD_VILLAGE", "No such village"));
        owners.answers.put(clash, new OwnerAnswer("CONFLICT", null, "DUPLICATE", "Already registered"));
        Map<String, Object> first = record(rejected, "registry.owner");
        first.put("tempNumber", tablet.tmp(1));
        Map<String, Object> dependant = record(UUID.randomUUID(), "health.report");
        dependant.put("refs", List.of(tablet.tmp(1)));
        upload(tablet, first, record(clash, "registry.owner"), dependant);
        workers.run();
        assertEquals("FAILED", statusOf(rejected));
        assertEquals("CONFLICT", statusOf(clash));
        assertEquals(3, count("SELECT count(*) FROM sync.rejected_content"));
        assertEquals("TMP_NOT_ACCEPTED", admin.queryForObject(
                "SELECT code FROM sync.receipt WHERE record_type = 'health.report'", String.class));
        assertEquals("No such village", results(tablet, 0).path("items").get(0).path("reason").asText());
    }

    @Test
    @Req("US-SYN-03")
    void aModuleThatIsDownIsTriedAgainAndOthersCarryOn() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID owner = UUID.randomUUID();
        UUID report = UUID.randomUUID();
        owners.down.add("registry");
        upload(tablet, record(owner, "registry.owner"), record(report, "health.report"));
        workers.run();
        assertEquals("PENDING", statusOf(owner));
        assertEquals("SYNCED", statusOf(report));
        owners.down.clear();
        workers.run();
        assertEquals("PENDING", statusOf(owner));
        later(Duration.ofHours(2));
        workers.run();
        assertEquals("SYNCED", statusOf(owner));
    }

    @Test
    @Req("FR-UR-88")
    void otherModulesCanAskWhetherATabletIsTheOfficers() throws Exception {
        Tablet tablet = activeTablet(officer);
        String url = "/internal/devices/" + tablet.number + "?accountId=";
        assertEquals(true, call("GET", url + officer.id(), null, null, KEY).body().path("allowed").asBoolean());
        assertEquals(false, call("GET", url + UUID.randomUUID(), null, null, KEY).body().path("allowed").asBoolean());
        assertEquals(401, call("GET", url + officer.id(), null, null).status());
    }

    @Test
    @Req("NFR-03")
    void oldContentGoesButNeverWhileARecordWaits() throws Exception {
        admin.execute("CREATE TABLE sync.content_2020_01 PARTITION OF sync.content "
                + "FOR VALUES FROM ('2020-01-01 00:00+00') TO ('2020-02-01 00:00+00')");
        admin.execute("INSERT INTO sync.queue (device, sync_id, priority, captured_at, received_at) VALUES "
                + "('TAB-0001', gen_random_uuid(), false, '2020-01-05', '2020-01-05')");
        maintenance.run();
        assertEquals(1, count("SELECT count(*) FROM pg_class WHERE relname = 'content_2020_01'"));
        admin.execute("DELETE FROM sync.queue");
        maintenance.run();
        assertEquals(0, count("SELECT count(*) FROM pg_class WHERE relname = 'content_2020_01'"));
        assertEquals(1, count("SELECT count(*) FROM pg_class WHERE relname = 'content_' || "
                + "to_char(now() + interval '12 months', 'YYYY_MM')"));
    }
}
