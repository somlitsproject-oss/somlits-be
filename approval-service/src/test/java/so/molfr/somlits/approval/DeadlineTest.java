package so.molfr.somlits.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.approval.client.StaffDirectory;
import so.molfr.somlits.approval.service.ReminderService;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;

@Import(DeadlineTest.Directory.class)
class DeadlineTest extends ApprovalTestBase {
    /** Who holds which role, as the auth service would answer. */
    static class FakeDirectory implements StaffDirectory {
        final Map<String, List<UUID>> holders = new HashMap<>();

        @Override
        public List<UUID> holders(String roleCode, String scopeLevel, String scopeCode) {
            return holders.getOrDefault(roleCode, new ArrayList<>());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Directory {
        @Bean @Primary FakeDirectory fakeDirectory() { return new FakeDirectory(); }
    }

    @Autowired ReminderService reminders;
    @Autowired FakeDirectory directory;

    @BeforeEach
    void noHolidays() {
        admin().update("DELETE FROM approval.holiday");
        admin().update("DELETE FROM approval.route WHERE type_code = 'A3' AND tier = 'PRIMARY'");
        admin().update("INSERT INTO approval.route VALUES ('A3','PRIMARY','R21','NATIONAL',NULL)");
        directory.holders.clear();
    }

    private String dueAt(String id) throws Exception {
        return call("GET", "/internal/approvals/" + id, null, null, KEY).body().path("dueAt").asText();
    }

    private long notices(String kind) {
        long found = 0;
        for (String notice : notices.sent) {
            if (notice.startsWith(kind + " ")) {
                found++;
            }
        }
        return found;
    }

    @Test
    @Req("FR-UR-09")
    void holidaysAndFridaysDoNotCount() throws Exception {
        Map<String, Object> holiday = Map.of("day", "2027-01-10", "name", "Public holiday");
        Map<String, Object> year = Map.of("year", 2027, "holidays", List.of(holiday));
        assertEquals(403, call("PUT", "/v1/holidays", requester.token(), year).status());
        assertEquals(204, call("PUT", "/v1/holidays", admin.token(), year).status());
        assertEquals("2027-01-10", call("GET", "/v1/holidays?year=2027", admin.token(), null)
                .body().get(0).path("day").asText());
        // Thursday + 2 working days, with Friday off and Sunday a holiday: Monday.
        assertEquals("2027-01-11T14:00:00Z", dueAt(create("A3", "k1")));
    }

    @Test
    @Req({"FR-UR-102", "BR-ALT-01"})
    void remindsOnceBeforeTheTargetTime() throws Exception {
        create("A3", "k1");
        reminders.run();
        assertEquals(0, notices("REMINDER"));
        later(Duration.ofDays(2).plusHours(8));   // Saturday evening, the working day before
        List<Integer> done = parallel(2, i -> new Callable<Integer>() {
            @Override
            public Integer call() {
                reminders.run();
                return i;
            }
        });
        assertEquals(2, done.size());
        assertEquals(1, notices("REMINDER"));
        reminders.run();
        assertEquals(1, notices("REMINDER"));
    }

    @Test
    @Req("FR-UR-102")
    void escalatesToSecondaryThenAdministration() throws Exception {
        String id = create("T1", "k1");
        reminders.run();
        assertEquals(0, notices("ESCALATION"));
        later(Duration.ofDays(7));
        reminders.run();
        reminders.run();
        assertEquals(1, notices("ESCALATION"));
        assertTrue(notices.sent.contains("ESCALATION " + id + " R29"), notices.sent.toString());
        later(Duration.ofDays(7));
        reminders.run();
        assertTrue(notices.sent.contains("ESCALATION " + id + " MOLFR_ADM"), notices.sent.toString());
        assertEquals(2, audited("APPROVAL_ESCALATED"));
    }

    @Test
    @Req({"FR-UR-102", "FR-UR-103"})
    void nationalViewListsOpenOverdueEscalatedAndCompleted() throws Exception {
        String first = create("A3", "k1");
        String second = create("A3", "k2");
        decide(second, admin, "APPROVE");
        assertEquals(403, call("GET", "/v1/approvals?status=OPEN", requester.token(), null).status());
        JsonNode open = call("GET", "/v1/approvals?status=OPEN", admin.token(), null).body();
        assertEquals(first, open.path("items").get(0).path("requestId").asText());
        assertEquals(1, open.path("items").size());
        assertEquals(0, view("OVERDUE").size());
        later(Duration.ofDays(5));
        reminders.run();
        Staff auditor = user("R22", Scope.NATIONAL);
        assertEquals(1, call("GET", "/v1/approvals?status=OVERDUE", auditor.token(), null)
                .body().path("items").size());
        Staff after = user("R21", Scope.NATIONAL);
        assertEquals(1, call("GET", "/v1/approvals?status=ESCALATED", after.token(), null)
                .body().path("items").size());
        assertEquals(second, call("GET", "/v1/approvals?status=COMPLETED", after.token(), null)
                .body().path("items").get(0).path("requestId").asText());
    }

    private JsonNode view(String status) throws Exception {
        return call("GET", "/v1/approvals?status=" + status, admin.token(), null).body().path("items");
    }

    @Test
    @Req({"BR-ADM-03", "NFR-13"})
    void administratorReassignsWithReason() throws Exception {
        String id = create("T1", "k1");
        Staff other = user("R13", Scope.district("0703"));
        String url = "/v1/approvals/" + id + "/reassign";
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", other.id());
        body.put("roleCode", "R13");
        assertEquals("REASON_REQUIRED", call("POST", url, admin.token(), body).code());
        body.put("reason", "Officer is on leave");
        assertEquals(403, call("POST", url, requester.token(), body).status());
        assertEquals("BAD_VALUE", call("POST", url, admin.token(), body).code());
        directory.holders.put("R13", List.of(other.id(), requester.id()));
        assertEquals(204, call("POST", url, admin.token(), body).status());
        Staff colleague = user("R13", Scope.district("0703"));
        assertEquals(0, tasks(colleague).body().path("items").size());
        assertEquals(200, decide(id, other, "APPROVE").status());
        assertEquals(1, audited("APPROVAL_REASSIGNED"));
        String own = create("T1", "k2");
        body.put("accountId", requester.id());
        assertEquals("OWN_REQUEST",
                call("POST", "/v1/approvals/" + own + "/reassign", admin.token(), body).code());
    }

    @Test
    @Req("BR-ADM-03")
    void coverageListsMissingAndRepeatedApprovers() throws Exception {
        UUID only = UUID.randomUUID();
        directory.holders.put("R21", List.of(only));
        JsonNode rows = call("GET", "/v1/approvals/coverage", admin.token(), null).body();
        assertEquals("OK", problem(rows, "A3", "PRIMARY"));
        assertEquals("SAME_PERSON", problem(rows, "A3", "SECONDARY"));
        assertEquals("MISSING", problem(rows, "A3", "ADMIN"));
        assertEquals(403, call("GET", "/v1/approvals/coverage", requester.token(), null).status());
    }

    private static String problem(JsonNode rows, String type, String tier) {
        for (JsonNode row : rows) {
            if (row.path("typeCode").asText().equals(type) && row.path("tier").asText().equals(tier)) {
                return row.path("problem").asText();
            }
        }
        return "not listed";
    }

    @Test
    @Req({"FR-UR-07", "FR-UR-09"})
    void onlyNationalAdministratorChangesRoutes() throws Exception {
        Map<String, Object> route = new HashMap<>();
        route.put("typeCode", "A3");
        route.put("tier", "PRIMARY");
        route.put("roleCode", "MOLFR_ADM");
        route.put("scopeLevel", "NATIONAL");
        Staff regional = user("R21", Scope.region("07"));
        assertEquals(403, call("PUT", "/v1/approval-routes", regional.token(), route).status());
        assertEquals(204, call("PUT", "/v1/approval-routes", admin.token(), route).status());
        assertEquals(1, audited("APPROVAL_ROUTE_CHANGED"));
        assertTrue(call("GET", "/v1/approval-routes", admin.token(), null).body().size() >= 3);
        route.put("typeCode", "NOPE");
        assertEquals("UNKNOWN_TYPE", call("PUT", "/v1/approval-routes", admin.token(), route).code());
    }

    @Test
    @Req({"BR-ADM-03", "FR-UR-44"})
    void onlyTheRoutedLevelReassignsAndOnlyToAnApprovingRole() throws Exception {
        String id = create("A3", "k1");
        Staff districtAdmin = user("R21", Scope.district("0703"));
        Staff auditor = user("R22", Scope.NATIONAL);
        directory.holders.put("R22", List.of(auditor.id()));
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", auditor.id());
        body.put("roleCode", "R22");
        body.put("reason", "moving it");
        String url = "/v1/approvals/" + id + "/reassign";
        assertEquals(403, call("POST", url, districtAdmin.token(), body).status());
        assertEquals("BAD_VALUE", call("POST", url, admin.token(), body).code());
    }
}
