package so.molfr.somlits.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import so.molfr.somlits.approval.service.OutcomeService;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.DevStaff;

class ApprovalTest extends ApprovalTestBase {
    @Autowired OutcomeService outcomes;
    /** The application's own database login. */
    @Autowired JdbcTemplate app;

    @Test
    @Req({"FR-UR-101", "FR-UR-103"})
    void createsAndRoutesARequest() throws Exception {
        Map<String, Object> body = request("A3", "k1", requester);
        body.put("checks", List.of(check("DOCUMENTS", true)));
        JsonNode made = send(body);
        assertEquals("PENDING", made.path("status").asText());
        String id = made.path("requestId").asText();
        assertEquals(3, count("SELECT count(*) FROM approval.assignment WHERE request_id = ?::uuid", id));
        assertEquals(1, audited("APPROVAL_REQUESTED"));
        JsonNode view = call("GET", "/v1/approvals/" + id, admin.token(), null).body();
        assertEquals("DOCUMENTS", view.path("checks").get(0).path("rule").asText());
        assertEquals("CREATED", view.path("history").get(0).path("event").asText());
        assertTrue(tasks(admin).body().path("items").get(0).path("canDecide").asBoolean());
    }

    @Test
    @Req("FR-UR-101")
    void sameRequestKeyReturnsSameRequest() throws Exception {
        String id = create("A3", "k1");
        assertEquals(id, create("A3", "k1"));
        Map<String, Object> other = request("A3", "k1", requester);
        other.put("subjectId", "someone-else");
        assertEquals("KEY_REUSED", send(other).path("code").asText());
        assertEquals(1, count("SELECT count(*) FROM approval.request"));
    }

    @Test
    @Req("FR-UR-101")
    void onlyOneOpenRequestPerSubject() throws Exception {
        create("A3", "k1");
        Map<String, Object> second = request("A3", "k2", requester);
        second.put("subjectId", "subject-k1");
        assertEquals("ALREADY_PENDING", send(second).path("code").asText());
        assertEquals(1, count("SELECT count(*) FROM approval.request_key"));
    }

    @Test
    @Req("NFR-03")
    void createsAListAndReportsEachItem() throws Exception {
        List<Object> list = new ArrayList<>();
        list.add(request("A3", "a", requester));
        list.add(request("NOPE", "b", requester));
        list.add(request("A3", "c", requester));
        JsonNode results = call("POST", "/internal/approvals", null, Map.of("requests", list), KEY)
                .body().path("results");
        assertEquals("PENDING", results.get(0).path("status").asText());
        assertEquals("UNKNOWN_TYPE", results.get(1).path("code").asText());
        assertEquals("PENDING", results.get(2).path("status").asText());
        List<Object> tooMany = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            tooMany.add(request("A3", "n" + i, requester));
        }
        assertEquals("BAD_VALUE",
                call("POST", "/internal/approvals", null, Map.of("requests", tooMany), KEY).code());
        assertEquals(401, call("POST", "/internal/approvals", null, Map.of("requests", list)).status());
    }

    @Test
    @Req({"FR-UR-07", "FR-UR-08"})
    void autoApprovesWhenSwitchedOff() throws Exception {
        settings.values.put("approval.A3.required", "false");
        JsonNode made = send(request("A3", "k1", requester));
        assertEquals("AUTO_APPROVED", made.path("status").asText());
        assertEquals(0, count("SELECT count(*) FROM approval.assignment"));
        assertEquals(1, count("SELECT count(*) FROM approval.outcome_outbox"));
        assertEquals(1, audited("APPROVAL_AUTO_APPROVED"));
    }

    @Test
    @Req("FR-UR-07")
    void stillRequiresApprovalWhenSettingsIsDown() throws Exception {
        assertEquals("PENDING", send(request("A3", "k1", requester)).path("status").asText());
    }

    @Test
    @Req("FR-UR-07")
    void typesOtherThanA1ToA3CannotBeSwitchedOff() throws Exception {
        settings.values.put("approval.T1.required", "false");
        assertEquals("PENDING", send(request("T1", "k1", requester)).path("status").asText());
    }

    @Test
    @Req("FR-UR-09")
    void targetDaysComeFromSettings() throws Exception {
        // Two working days from Thursday: Friday is off, so Saturday and Sunday. Due 17:00 Mogadishu.
        String id = create("A3", "k1");
        assertEquals("2027-01-10T14:00:00Z",
                call("GET", "/internal/approvals/" + id, null, null, KEY).body().path("dueAt").asText());
        settings.values.put("approval.A3.sla-days", "4");
        String other = create("A3", "k2");
        assertEquals("2027-01-12T14:00:00Z",
                call("GET", "/internal/approvals/" + other, null, null, KEY).body().path("dueAt").asText());
    }

    @Test
    @Req({"FR-UR-103", "BR-ADM-03"})
    void taskListShowsOnlyOwnRoleAndArea() throws Exception {
        create("T1", "k1");
        assertEquals(1, tasks(user("R13", Scope.district("0703"))).body().path("items").size());
        assertEquals(0, tasks(user("R13", Scope.district("0704"))).body().path("items").size());
        assertEquals(1, tasks(user("R29", Scope.region("07"))).body().path("items").size());
        assertEquals(0, tasks(user("R29", Scope.region("22"))).body().path("items").size());
        assertEquals(1, tasks(user("R13", Scope.region("07"))).body().path("items").size());
        assertEquals(0, tasks(admin).body().path("items").size());
    }

    @Test
    @Req({"FR-UR-103", "NFR-03"})
    void taskListPagesByKeyset() throws Exception {
        for (int i = 0; i < 5; i++) {
            create("A3", "k" + i);
        }
        Set<String> seen = new HashSet<>();
        String url = "/v1/approvals/tasks?limit=2";
        int pages = 0;
        while (url != null) {
            JsonNode page = call("GET", url, admin.token(), null).body();
            for (JsonNode item : page.path("items")) {
                assertTrue(seen.add(item.path("requestId").asText()), "shown twice");
            }
            pages++;
            url = null;
            if (page.path("next").isTextual()) {
                url = "/v1/approvals/tasks?limit=2&cursor=" + page.path("next").asText();
            }
        }
        assertEquals(5, seen.size());
        assertEquals(3, pages);
        assertEquals("BAD_VALUE", call("GET", "/v1/approvals/tasks?limit=101", admin.token(), null).code());
    }

    @Test
    @Req("FR-UR-101")
    void approveReturnAndReject() throws Exception {
        String approved = create("A3", "k1");
        String returned = create("A3", "k2");
        String rejected = create("A3", "k3");
        assertEquals(200, decide(approved, admin, "APPROVE").status());
        assertEquals(200, decide(returned, admin, "RETURN", "Photo is missing").status());
        assertEquals(200, decide(rejected, admin, "REJECT", "Not an officer").status());
        assertEquals("APPROVED", status(approved));
        assertEquals("RETURNED", status(returned));
        assertEquals("REJECTED", status(rejected));
        assertEquals(3, count("SELECT count(*) FROM approval.decision"));
        assertEquals(3, count("SELECT count(*) FROM approval.outcome_outbox"));
        assertEquals(0, count("SELECT count(*) FROM approval.assignment"));
        // The same decision sent again is answered, not recorded twice.
        assertEquals(200, decide(approved, admin, "APPROVE").status());
        assertEquals("ALREADY_DECIDED", decide(approved, secondAdmin, "APPROVE").code());
    }

    @Test
    @Req({"FR-UR-101", "NFR-13"})
    void returnAndRejectNeedAReason() throws Exception {
        String id = create("A3", "k1");
        assertEquals("REASON_REQUIRED", decide(id, admin, "RETURN").code());
        assertEquals("REASON_REQUIRED", decide(id, admin, "REJECT", "  ").code());
        assertEquals("PERSONAL_DATA", decide(id, admin, "REJECT", "Call +252615550000").code());
        assertEquals("BAD_VALUE", decide(id, admin, "MAYBE").code());
        assertEquals("PENDING", status(id));
    }

    @Test
    @Req("FR-UR-101")
    void returnedRequestCanBeResubmitted() throws Exception {
        String id = create("A3", "k1");
        String url = "/internal/approvals/" + id + "/resubmit";
        assertEquals("ALREADY_PENDING", call("POST", url, null, Map.of(), KEY).code());
        decide(id, admin, "RETURN", "Photo is missing");
        Reply again = call("POST", url, null, Map.of("checks", List.of(check("DOCUMENTS", true))), KEY);
        assertEquals("PENDING", again.body().path("status").asText());
        assertEquals(2, again.body().path("round").asInt());
        assertEquals(200, decide(id, admin, "APPROVE").status());
        assertEquals(2, count("SELECT count(*) FROM approval.decision"));
    }

    @Test
    @Req({"FR-UR-44", "FR-UR-83"})
    void requesterAndRegistrarCannotDecide() throws Exception {
        String own = send(request("A3", "k1", admin)).path("requestId").asText();
        assertEquals("OWN_REQUEST", decide(own, admin, "APPROVE", "", "I insist").code());
        Map<String, Object> body = request("A3", "k2", requester);
        body.put("excludedApprovers", List.of(admin.id()));
        String registered = send(body).path("requestId").asText();
        assertEquals("OWN_REQUEST", decide(registered, admin, "APPROVE").code());
        assertEquals(200, decide(registered, secondAdmin, "APPROVE").status());
        assertEquals(403, decide(own, requester, "APPROVE").status());
    }

    @Test
    @Req("FR-UR-101")
    void twoDecisionsAtOnceRecordOne() throws Exception {
        String id = create("A3", "k1");
        List<Staff> admins = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            admins.add(user("R21", Scope.NATIONAL));
        }
        List<Integer> statuses = parallel(12, i -> new Callable<Integer>() {
            @Override
            public Integer call() throws Exception {
                return decide(id, admins.get(i), "APPROVE").status();
            }
        });
        int accepted = 0;
        for (Integer code : statuses) {
            if (code == 200) {
                accepted++;
            }
        }
        assertEquals(1, accepted, statuses.toString());
        assertEquals(1, count("SELECT count(*) FROM approval.decision"));
        assertEquals(1, count("SELECT count(*) FROM approval.outcome_outbox"));
    }

    @Test
    @Req("FR-UR-102")
    void backupReadsButCannotDecideBeforeTheTargetTime() throws Exception {
        String id = create("T1", "k1");
        Staff regional = user("R29", Scope.region("07"));
        assertFalse(tasks(regional).body().path("items").get(0).path("canDecide").asBoolean());
        assertEquals(200, call("GET", "/v1/approvals/" + id, regional.token(), null).status());
        assertEquals("NOT_YOUR_TURN", decide(id, regional, "APPROVE").code());
        later(Duration.ofDays(8));
        Staff later = user("R29", Scope.region("07"));
        assertEquals(200, decide(id, later, "APPROVE").status());
    }

    @Test
    @Req("FR-UR-101")
    void failedCheckBlocksApproval() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("checks", List.of(check("LICENCE", false)));
        String id = send(body).path("requestId").asText();
        Staff district = user("R13", Scope.district("0703"));
        assertEquals("CHECK_FAILED", decide(id, district, "APPROVE").code());
        assertEquals("CHECK_FAILED", decide(id, district, "APPROVE", "", "I insist").code());
        assertEquals(200, decide(id, district, "REJECT", "Licence has expired").status());
    }

    @Test
    @Req({"BR-ADM-03", "NFR-13"})
    void nextLevelOverridesWithReason() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("checks", List.of(check("LICENCE", false)));
        String id = send(body).path("requestId").asText();
        Staff regional = user("R29", Scope.region("07"));
        assertEquals("CHECK_FAILED", decide(id, regional, "APPROVE", "", "  ").code());
        assertEquals(200, decide(id, regional, "APPROVE", "", "Renewal seen on paper").status());
        assertEquals(1, count("SELECT count(*) FROM approval.decision WHERE override_reason IS NOT NULL"));
        assertEquals(1, audited("APPROVAL_OVERRIDDEN"));
    }

    @Test
    @Req("FR-DP-09")
    void possibleDuplicateOnlyFlags() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("checks", List.of(check("DUPLICATE", false)));
        JsonNode made = send(body);
        assertEquals("PENDING", made.path("status").asText());
        assertEquals(200, decide(made.path("requestId").asText(), user("R13", Scope.district("0703")), "APPROVE")
                .status());
    }

    @Test
    @Req("NFR-10")
    void refusesSignInWithoutSecondFactor() throws Exception {
        String weak = DevStaff.token("anyone", clock.instant(), false);
        assertEquals(403, call("GET", "/v1/approvals/tasks", weak, null).status());
        assertEquals(401, call("GET", "/v1/approvals/tasks", null, null).status());
    }

    @Test
    @Req({"FR-UR-105", "NFR-13"})
    void everyStepIsAudited() throws Exception {
        String id = create("A3", "k1");
        decide(id, requester, "APPROVE");
        decide(id, admin, "APPROVE");
        assertEquals(1, audited("APPROVAL_REQUESTED"));
        assertEquals(1, audited("APPROVAL_APPROVED"));
        assertEquals(1, audited("ACCESS_DENIED"));
    }

    @Test
    @Req("FR-UR-105")
    void historyCannotBeChanged() throws Exception {
        decide(create("A3", "k1"), admin, "APPROVE");
        assertThrows(DataAccessException.class, () -> app.update("UPDATE approval.history SET detail = 'x'"));
        assertThrows(DataAccessException.class, () -> app.update("DELETE FROM approval.decision"));
        assertThrows(DataAccessException.class, () -> app.update("DELETE FROM approval.request"));
    }

    @Test
    @Req("FR-UR-101")
    void outcomeIsRetriedUntilAccepted() throws Exception {
        decide(create("A3", "k1"), admin, "APPROVE");
        sender.down = true;
        outcomes.deliver();
        assertEquals(1, count("SELECT count(*) FROM approval.outcome_outbox"));
        sender.down = false;
        outcomes.deliver();
        assertEquals(0, sender.sent.size(), "not before the retry time");
        later(Duration.ofMinutes(10));
        outcomes.deliver();
        assertEquals(1, sender.sent.size());
        assertTrue(sender.sent.get(0).startsWith("auth "), sender.sent.get(0));
        assertTrue(sender.sent.get(0).contains("\"result\":\"APPROVED\""), sender.sent.get(0));
        assertEquals(0, count("SELECT count(*) FROM approval.outcome_outbox"));
    }

    @Test
    @Req("NFR-03")
    void bulkDecisionReportsEachItem() throws Exception {
        String first = create("A3", "k1");
        String second = send(request("A3", "k2", admin)).path("requestId").asText();
        List<Object> list = new ArrayList<>();
        for (String id : new String[] {first, second}) {
            Map<String, Object> item = new HashMap<>();
            item.put("requestId", id);
            item.put("choice", "APPROVE");
            list.add(item);
        }
        JsonNode results = call("POST", "/v1/approvals/decisions", admin.token(), Map.of("decisions", list))
                .body().path("results");
        assertEquals("APPROVED", results.get(0).path("status").asText());
        assertEquals("OWN_REQUEST", results.get(1).path("code").asText());
    }

    @Test
    @Req("FR-UR-44")
    void anEmptyExcludedApproverIsRefused() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("excludedApprovers", java.util.Arrays.asList((Object) null));
        assertTrue(send(body).toString().contains("BAD_VALUE"));
    }

    @Test
    @Req("BR-ADM-03")
    void aPrimaryApproverCannotOverrideAsTheirOwnBackup() throws Exception {
        Map<String, Object> body = request("A3", "k1", requester);
        body.put("checks", List.of(check("LICENCE", false)));
        String id = send(body).path("requestId").asText();
        assertEquals("CHECK_FAILED", decide(id, admin, "APPROVE", "", "I say so").code());
        Staff molfr = user("MOLFR_ADM", Scope.NATIONAL);
        assertEquals(200, decide(id, molfr, "APPROVE", "", "Seen on paper").status());
    }

    @Test
    @Req("BR-ADM-03")
    void resubmittingCannotDropAFailedCheck() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("checks", List.of(check("LICENCE", false)));
        String id = send(body).path("requestId").asText();
        Staff district = user("R13", Scope.district("0703"));
        decide(id, district, "RETURN", "Licence has expired");
        String url = "/internal/approvals/" + id + "/resubmit";
        assertEquals("CHECKS_MISSING", call("POST", url, null, Map.of(), KEY).code());
        assertEquals(200, call("POST", url, null, Map.of("checks", List.of(check("LICENCE", true))), KEY).status());
        assertEquals(200, decide(id, district, "APPROVE").status());
    }

    @Test
    @Req("FR-UR-101")
    void aSlowJobDoesNotHoldUpTheOthers() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch second = new java.util.concurrent.CountDownLatch(1);
        try {
            scheduler.schedule(() -> {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, java.time.Instant.now());
            scheduler.schedule(second::countDown, java.time.Instant.now());
            assertTrue(second.await(3, java.util.concurrent.TimeUnit.SECONDS), "a second job must still run");
        } finally {
            release.countDown();
        }
    }

    @Autowired org.springframework.scheduling.TaskScheduler scheduler;

    @Test
    @Req("NFR-13")
    void theDecisionRecordsTheApproversDevice() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("deviceId", "REQUESTER-TABLET");
        String id = send(body).path("requestId").asText();
        Staff district = user("R13", Scope.district("0703"));
        call("POST", "/v1/approvals/" + id + "/decision", district.token(), Map.of("choice", "APPROVE"),
                "X-Device-Id", "APPROVER-PHONE");
        assertEquals(1, count("SELECT count(*) FROM approval.decision WHERE device_id = 'APPROVER-PHONE'"));
    }

    @Test
    @Req("FR-UR-101")
    void oneBadItemDoesNotFailAListOfNewRequests() throws Exception {
        Map<String, Object> bad = request("T1", "k2", requester);
        bad.put("subjectId", "a\u0000b");
        Reply reply = call("POST", "/internal/approvals", null, Map.of("requests",
                List.of(request("T1", "k1", requester), bad, request("T1", "k3", requester))), KEY);
        assertEquals(200, reply.status());
        assertEquals(3, reply.body().path("results").size());
        assertEquals(2, count("SELECT count(*) FROM approval.request"));
    }

    @Test
    @Req("FR-UR-101")
    void oneBadItemDoesNotFailAListOfDecisions() throws Exception {
        String first = create("T1", "k1");
        String second = create("T1", "k2");
        Staff district = user("R13", Scope.district("0703"));
        Reply reply = call("POST", "/v1/approvals/decisions", district.token(), Map.of("decisions", List.of(
                Map.of("requestId", first, "choice", "APPROVE", "note", "a\u0000b"),
                Map.of("requestId", second, "choice", "APPROVE"))));
        assertEquals(200, reply.status());
        assertEquals(2, reply.body().path("results").size());
        assertEquals("APPROVED", status(second));
        assertEquals("PENDING", status(first));
    }

    @Test
    @Req("FR-DP-09")
    void aCheckDetailMayNotCarryAPhoneNumber() throws Exception {
        Map<String, Object> body = request("T1", "k1", requester);
        body.put("checks", List.of(Map.of("rule", "IDENTITY", "passed", false, "detail", "phone 0615550000")));
        assertTrue(send(body).toString().contains("PERSONAL_DATA"));
    }
}
