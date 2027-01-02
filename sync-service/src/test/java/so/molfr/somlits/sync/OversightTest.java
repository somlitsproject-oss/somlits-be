package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.sync.service.LateService;
import so.molfr.somlits.sync.service.WorkerService;

class OversightTest extends SyncTestBase {
    @Autowired WorkerService workers;
    @Autowired LateService late;

    private void lastSynced(Tablet tablet, Duration ago) {
        admin.update("UPDATE sync.device SET last_sync_at = ? WHERE number = ?",
                clock.instant().minus(ago).atOffset(ZoneOffset.UTC), tablet.number);
    }

    @Test
    @Req("US-SYN-02")
    void aTabletGetsChangesForItsOwnDistrictOnly() throws Exception {
        Tablet tablet = activeTablet(officer);
        Reply pack = fromTablet(tablet, "GET", "/v1/sync/pack/registry?cursor=c1", null);
        assertEquals(200, pack.status(), pack.body().toString());
        assertEquals("c2", pack.body().path("cursor").asText());
        assertEquals("registry 0703 c1 500", owners.lastChanges);
        assertEquals("NOT_FOUND", fromTablet(tablet, "GET", "/v1/sync/pack/nothing", null).code());
    }

    @Test
    @Req("BR-DSH-02")
    void theDistrictSupervisorSeesTheirOwnTablets() throws Exception {
        Tablet tablet = activeTablet(officer);
        UUID bad = UUID.randomUUID();
        owners.answers.put(bad, new OwnerAnswer("REJECTED", null, "X", "x"));
        upload(tablet, record(bad, "registry.owner"));
        workers.run();
        upload(tablet, record(UUID.randomUUID(), "registry.owner"));
        hello(tablet, 1, 4);
        Staff supervisor = users.add("R13", Scope.district("0703"), clock.instant());
        JsonNode item = call("GET", "/v1/sync/status?district=0703", supervisor.token(), null)
                .body().path("items").get(0);
        assertEquals(tablet.number, item.path("number").asText());
        assertEquals(4, item.path("waiting").asInt());
        assertEquals(1, item.path("processing").asInt());
        assertEquals(1, item.path("refused").asInt());
        assertEquals(false, item.path("late").asBoolean());
        lastSynced(tablet, Duration.ofHours(25));
        assertEquals(true, call("GET", "/v1/sync/status?district=0703", manager.token(), null)
                .body().path("items").get(0).path("late").asBoolean());
        assertEquals(403, call("GET", "/v1/sync/status?district=0704", supervisor.token(), null).status());
        assertEquals(403, call("GET", "/v1/sync/status", supervisor.token(), null).status());
        assertEquals(403, call("GET", "/v1/sync/status?district=0703", officer.token(), null).status());
    }

    @Test
    @Req("BR-ALT-01")
    void aTabletThatStopsSyncingIsReportedOnce() throws Exception {
        Tablet tablet = activeTablet(officer);
        lastSynced(tablet, Duration.ofDays(6));
        late.run();
        assertEquals(List.of(), notices.sent);
        lastSynced(tablet, Duration.ofDays(8));
        late.run();
        late.run();
        assertEquals(List.of(tablet.number + " 0703"), notices.sent);
        hello(tablet, 1, 0);
        lastSynced(tablet, Duration.ofDays(8));
        late.run();
        assertEquals(2, notices.sent.size());
    }
}
