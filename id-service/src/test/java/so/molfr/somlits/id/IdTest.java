package so.molfr.somlits.id;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.HashSet;
import java.util.Map;

import org.junit.jupiter.api.Test;
import so.molfr.somlits.test.ServiceTest;
import so.molfr.somlits.security.Scope;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.test.FakeAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.id.api.IdClient;
import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdScope;

@Import(FakeAccess.Config.class)
class IdTest extends ServiceTest {
    @Autowired
    IdClient ids;
    @Autowired
    TransactionTemplate tx;
    @Autowired
    FakeAccess users;

    private Staff staff(String role, Scope scope) {
        return users.add(role, scope, clock.instant());
    }

    private Staff admin() {
        return staff("R21", Scope.NATIONAL);
    }

    @Override
    protected String tables() {
        return "identity.id_sequence, identity.id_issued";
    }

    private Reply issue(String token, String key, Object body) throws Exception {
        return call("POST", "/v1/ids", token, body, "Idempotency-Key", key);
    }

    @Test
    @Req({"FR-UR-11", "FR-UR-18", "US-INT-01"})
    void issuesAndReplays() throws Exception {
        String t = admin().token();
        var owner = Map.of("kind", "OWNER", "region", "07");
        Reply first = issue(t, "k1", owner);
        assertEquals(201, first.status());
        assertEquals("SO-07-0000001-1", first.body().path("value").asText());
        Reply again = issue(t, "k1", owner);
        assertEquals(200, again.status());
        assertEquals(first.body(), again.body());
        assertEquals("SO-07-0000002-9", issue(t, "k2", owner).body().path("value").asText());
        assertEquals("KEY_REUSED", issue(t, "k1", Map.of("kind", "OWNER", "region", "22")).code());
        assertEquals("0703000018",
                issue(t, "k3", Map.of("kind", "PIN", "region", "07", "district", "03")).body().path("value").asText());
    }

    @Test
    @Req({"FR-UR-18", "ID-P1"})
    void refusesBadRequests() throws Exception {
        String t = admin().token();
        assertEquals("NOT_ISSUABLE", issue(t, "a", Map.of("kind", "ANIMAL")).code());
        assertEquals("BAD_SCOPE", issue(t, "b", Map.of("kind", "OWNER")).code());
        assertEquals("BAD_SCOPE", issue(t, "c", Map.of("kind", "OWNER", "region", "7")).code());
        assertEquals("UNKNOWN_KIND", issue(t, "d", Map.of("kind", "NOPE")).code());
        assertEquals("MISSING_KEY", call("POST", "/v1/ids", t, Map.of("kind", "TABLET")).code());
        assertEquals(401, issue(null, "e", Map.of("kind", "TABLET")).status());
        assertEquals(403, issue(staff(null, null).token(), "f", Map.of("kind", "TABLET")).status());
        admin.update("INSERT INTO identity.id_sequence VALUES ('TABLET', 'ALL', 9999)");
        assertEquals("SEQUENCE_FULL", issue(t, "g", Map.of("kind", "TABLET")).code());
        assertEquals(9999, count("SELECT last_value FROM identity.id_sequence WHERE id_type = 'TABLET'"));
    }

    @Test
    @Req("FR-UR-18")
    void parallelCallsNeverShareANumber() throws Exception {
        var values = parallel(100, i -> () -> ids.issue(IdKind.OWNER, IdScope.region("07"), "p" + i, "test"));
        assertEquals(100, new HashSet<>(values).size());
        assertEquals(100, count("SELECT max(seq) FROM identity.id_issued"));
        var same = parallel(20, i -> () -> ids.issue(IdKind.OWNER, IdScope.region("22"), "one-key", "test"));
        assertEquals(1, new HashSet<>(same).size());
        assertEquals(1, count("SELECT count(*) FROM identity.id_issued WHERE request_key = 'one-key'"));
    }

    @Test
    @Req("FR-UR-18")
    void yearIsMogadishuTimeAndRollbackLeavesNothing() {
        clock.fix(Instant.parse("2026-12-31T22:00:00Z"));
        assertEquals("MP-07-2027-000001", ids.issue(IdKind.PERMIT, IdScope.region("07"), "y", "test"));
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
            ids.issue(IdKind.TABLET, IdScope.none(), "rolled-back", "test");
            throw new IllegalStateException("caller failed");
        }));
        assertEquals(0, count("SELECT count(*) FROM identity.id_issued WHERE request_key = 'rolled-back'"));
    }
}
