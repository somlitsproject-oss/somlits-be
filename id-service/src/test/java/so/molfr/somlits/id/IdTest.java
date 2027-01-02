package so.molfr.somlits.id;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessException;
import so.molfr.somlits.test.ServiceTest;
import so.molfr.somlits.security.Scope;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.test.FakeAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.id.service.IdService;
import so.molfr.somlits.id.model.IdKind;
import so.molfr.somlits.id.model.IdScope;

@Import(FakeAccess.Config.class)
@ExtendWith(OutputCaptureExtension.class)
class IdTest extends ServiceTest {
    @Autowired
    IdService ids;
    @Autowired
    TransactionTemplate tx;
    @Autowired
    FakeAccess users;

    private static final String KEY = "local-only-internal-key-not-for-production";

    @Override
    protected String tables() {
        return "identity.id_sequence, identity.id_issued";
    }

    /** A call from another SOMLITS service, on behalf of a user. */
    private Reply issue(String requestKey, Map<String, String> body) throws Exception {
        var withActor = new HashMap<>(body);
        withActor.putIfAbsent("issuedBy", "test-user");
        return call("POST", "/internal/ids", null, withActor, "X-Internal-Key", KEY, "Idempotency-Key", requestKey);
    }

    @Test
    @Req({"FR-UR-11", "FR-UR-18", "US-INT-01"})
    void issuesAndReplays() throws Exception {
        var owner = Map.of("kind", "OWNER", "region", "07");
        Reply first = issue("k1", owner);
        assertEquals(201, first.status());
        assertEquals("SO-07-0000001-1", first.body().path("value").asText());
        Reply again = issue("k1", owner);
        assertEquals(200, again.status());
        assertEquals(first.body(), again.body());
        assertEquals("SO-07-0000002-9", issue("k2", owner).body().path("value").asText());
        assertEquals("KEY_REUSED", issue("k1", Map.of("kind", "OWNER", "region", "22")).code());
        assertEquals("0703000018",
                issue("k3", Map.of("kind", "PIN", "region", "07", "district", "03")).body().path("value").asText());
    }

    @Test
    @Req({"FR-UR-18", "ID-P1"})
    void refusesBadRequests() throws Exception {
        assertEquals("NOT_ISSUABLE", issue("a", Map.of("kind", "ANIMAL")).code());
        assertEquals("BAD_SCOPE", issue("b", Map.of("kind", "OWNER")).code());
        assertEquals("BAD_SCOPE", issue("c", Map.of("kind", "OWNER", "region", "7")).code());
        assertEquals("UNKNOWN_KIND", issue("d", Map.of("kind", "NOPE")).code());
        assertEquals("MISSING_KEY", call("POST", "/internal/ids", null, Map.of("kind", "TABLET", "issuedBy", "x"), "X-Internal-Key", KEY).code());
        assertEquals("MISSING_ACTOR", issue("e", Map.of("kind", "TABLET", "issuedBy", " ")).code());
        admin.update("INSERT INTO identity.id_sequence VALUES ('TABLET', 'ALL', 9999)");
        assertEquals("SEQUENCE_FULL", issue("g", Map.of("kind", "TABLET")).code());
        assertEquals(9999, count("SELECT last_value FROM identity.id_sequence WHERE id_type = 'TABLET'"));
    }

    @Test
    @Req({"FR-UR-18", "BR-ADM-01"})
    void onlyOtherServicesMayIssue() throws Exception {
        String admin = users.add("R21", Scope.NATIONAL, clock.instant()).token();
        var tablet = Map.of("kind", "TABLET", "issuedBy", "x");
        assertEquals(401, call("POST", "/internal/ids", null, tablet, "Idempotency-Key", "p1").status());
        assertEquals(401, call("POST", "/internal/ids", admin, tablet, "Idempotency-Key", "p2").status());
        Reply wrong = call("POST", "/internal/ids", null, tablet, "X-Internal-Key", "wrong",
                "Idempotency-Key", "p3");
        assertEquals(401, wrong.status());
        assertEquals("UNAUTHENTICATED", wrong.code());
        assertEquals(404, call("POST", "/v1/ids", admin, tablet, "Idempotency-Key", "p4").status());
        assertEquals(0, count("SELECT count(*) FROM identity.id_issued"));
    }

    @Test
    @Req({"FR-UR-12", "US-INT-01"})
    void signedInUsersCanCheckANumber() throws Exception {
        String t = users.add("R21", Scope.NATIONAL, clock.instant()).token();
        String url = "/v1/ids/validate?kind=OWNER&value=";
        assertEquals(true, call("GET", url + "SO-07-0045128-9", t, null).body().path("valid").asBoolean());
        assertEquals(false, call("GET", url + "SO-07-0045218-9", t, null).body().path("valid").asBoolean());
        assertEquals("UNKNOWN_KIND", call("GET", "/v1/ids/validate?kind=NOPE&value=1", t, null).code());
        assertEquals(401, call("GET", url + "SO-07-0045128-9", null, null).status());
    }

    @Test
    @Req("FR-UR-18")
    void anIssuedNumberCannotBeEditedOrDeleted() throws Exception {
        issue("keep", Map.of("kind", "TABLET"));
        for (String sql : List.of("UPDATE identity.id_issued SET id_value = 'TAB-9999'",
                "DELETE FROM identity.id_issued", "TRUNCATE identity.id_issued")) {
            assertThrows(DataAccessException.class, () -> admin.execute(sql), sql);
        }
        assertEquals(1, count("SELECT count(*) FROM identity.id_issued WHERE id_value = 'TAB-0001'"));
    }

    @Test
    @Req("NFR-16")
    void issuedNumbersStayOutOfTheLogs(CapturedOutput output) throws Exception {
        String value = issue("quiet", Map.of("kind", "OWNER", "region", "07")).body().path("value").asText();
        assertEquals("SO-07-0000001-1", value);
        assertFalse(output.getAll().contains(value), "the number was logged");
    }

    @Test
    @Req("FR-UR-18")
    void parallelCallsNeverShareANumber() throws Exception {
        var values = parallel(100, i -> () -> ids.issue(IdKind.OWNER, IdScope.region("07"), "p" + i, "test").getValue());
        assertEquals(100, new HashSet<>(values).size());
        assertEquals(100, count("SELECT max(seq) FROM identity.id_issued"));
        var same = parallel(20, i -> () -> ids.issue(IdKind.OWNER, IdScope.region("22"), "one-key", "test").getValue());
        assertEquals(1, new HashSet<>(same).size());
        assertEquals(1, count("SELECT count(*) FROM identity.id_issued WHERE request_key = 'one-key'"));
    }

    @Test
    @Req("FR-UR-18")
    void yearIsMogadishuTimeAndRollbackLeavesNothing() {
        clock.fix(Instant.parse("2026-12-31T22:00:00Z"));
        assertEquals("MP-07-2027-000001", ids.issue(IdKind.PERMIT, IdScope.region("07"), "y", "test").getValue());
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
            ids.issue(IdKind.TABLET, IdScope.none(), "rolled-back", "test");
            throw new IllegalStateException("caller failed");
        }));
        assertEquals(0, count("SELECT count(*) FROM identity.id_issued WHERE request_key = 'rolled-back'"));
    }
}
