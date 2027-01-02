package so.molfr.somlits.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.auth.client.ApprovalClient;
import so.molfr.somlits.auth.model.ApprovalStatus;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.test.ServiceTest;

@Import({AccountsTest.Numbers.class, StaffRequestTest.Approvals.class})
class StaffRequestTest extends ServiceTest {
    private static final String[] KEY = {"X-Internal-Key", "local-only-internal-key-not-for-production"};

    static class FakeApproval implements ApprovalClient {
        final List<UUID> submitted = new ArrayList<>();
        int resubmitted;
        boolean down;
        /** The approval service does the work, but its answer never arrives. */
        boolean lostReply;
        /** What was decided, by staff request id; the approval id is derived from it. */
        final Map<UUID, ApprovalStatus> decisions = new HashMap<>();

        @Override
        public UUID submit(UUID staffRequestId, UUID requesterId, String districtCode) {
            if (down) {
                throw new ApiException("APPROVAL_SERVICE_UNAVAILABLE", 503, "down");
            }
            submitted.add(staffRequestId);
            if (lostReply) {
                throw new ApiException("APPROVAL_SERVICE_UNAVAILABLE", 503, "lost");
            }
            return approvalId(staffRequestId);
        }

        static UUID approvalId(UUID staffRequestId) {
            return UUID.nameUUIDFromBytes(staffRequestId.toString().getBytes());
        }

        @Override
        public ApprovalStatus status(UUID approvalId) {
            for (Map.Entry<UUID, ApprovalStatus> entry : decisions.entrySet()) {
                if (approvalId(entry.getKey()).equals(approvalId)) {
                    ApprovalStatus decided = entry.getValue();
                    return new ApprovalStatus("A3", entry.getKey().toString(), decided.getStatus(), decided.getRound(),
                            decided.getReason(), decided.getDecidedBy());
                }
            }
            return new ApprovalStatus("A3", null, "PENDING", 1, null, null);
        }

        @Override
        public void resubmit(UUID approvalId) {
            resubmitted++;
            if (lostReply) {
                throw new ApiException("APPROVAL_SERVICE_UNAVAILABLE", 503, "lost");
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Approvals {
        @Bean @Primary FakeApproval approvals() { return new FakeApproval(); }
    }

    @Autowired AccountService accounts;
    @Autowired FakeApproval approvals;

    private String supervisor;
    private String supervisorSubject;
    private String lastSubject;

    @Override
    protected String tables() {
        return "auth.auth_account, auth.staff_profile, auth.role_assignment, auth.staff_request";
    }

    @BeforeEach
    void people() {
        approvals.submitted.clear();
        approvals.resubmitted = 0;
        approvals.down = false;
        approvals.lostReply = false;
        approvals.decisions.clear();
        supervisor = signIn("supervisor", "R13", Scope.district("0703"));
        supervisorSubject = lastSubject;
    }

    private String signIn(String name, String role, Scope scope) {
        String subject = name + "-" + UUID.randomUUID();
        UUID id = accounts.linkStaffAccount(null, DevStaff.ISSUER, subject);
        accounts.grantRole(id, role, scope, null, null);
        lastSubject = subject;
        return DevStaff.token(subject, clock.instant(), true);
    }

    private static Map<String, Object> person(String district) {
        Map<String, Object> role = Map.of("roleCode", "R13", "scopeLevel", "DISTRICT", "scopeCode", district);
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "Amina Hassan");
        body.put("nationalId", "NID-77");
        body.put("phone", "+252615550077");
        body.put("office", "Baidoa district office");
        body.put("job", "Field officer");
        body.put("entraObjectId", "entra-77");
        body.put("roles", List.of(role));
        return body;
    }

    private Reply ask(String token, Object body) throws Exception {
        return call("POST", "/v1/staff-requests", token, body);
    }

    private Reply outcome(String requestId, String result, int round, String reason) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("requestId", FakeApproval.approvalId(UUID.fromString(requestId)));
        body.put("subjectId", requestId);
        body.put("round", round);
        body.put("result", result);
        body.put("reason", reason);
        body.put("decidedBy", UUID.randomUUID());
        body.put("decidedAt", Instant.now().toString());
        return call("POST", "/internal/approval-outcomes", null, body, KEY);
    }

    /** The approval service decides, then tells auth. */
    private Reply decided(String requestId, String result, int round, String reason) throws Exception {
        approvals.decisions.put(UUID.fromString(requestId),
                new ApprovalStatus(null, null, result, round, reason, UUID.randomUUID()));
        return outcome(requestId, result, round, reason);
    }

    private long accountsStored() {
        return count("SELECT count(*) FROM auth.staff_profile");
    }

    @Test
    @Req("FR-UR-94")
    void supervisorRequestNeedsApproval() throws Exception {
        Reply made = ask(supervisor, person("0703"));
        assertEquals(202, made.status(), made.body().toString());
        String id = made.body().path("requestId").asText();
        assertEquals(1, approvals.submitted.size());
        assertEquals(0, accountsStored());
        JsonNode view = call("GET", "/v1/staff-requests/" + id, supervisor, null).body();
        assertEquals("PENDING", view.path("status").asText());
        assertEquals("Amina Hassan", view.path("details").path("fullName").asText());
        assertEquals("ALREADY_PENDING", ask(supervisor, person("0703")).code());
        String stranger = signIn("stranger", "R13", Scope.district("0704"));
        assertEquals(403, call("GET", "/v1/staff-requests/" + id, stranger, null).status());
    }

    @Test
    @Req("FR-UR-94")
    void approvalCreatesTheAccountOnce() throws Exception {
        String id = ask(supervisor, person("0703")).body().path("requestId").asText();
        assertEquals(204, decided(id, "APPROVED", 1, null).status());
        assertEquals(204, decided(id, "APPROVED", 1, null).status());
        assertEquals(1, accountsStored());
        assertEquals("APPROVED", call("GET", "/v1/staff-requests/" + id, supervisor, null)
                .body().path("status").asText());
        assertEquals(401, call("POST", "/internal/approval-outcomes", null, Map.of()).status());
    }

    @Test
    @Req("FR-UR-94")
    void returnedRequestCanBeCorrectedAndSentAgain() throws Exception {
        String id = ask(supervisor, person("0703")).body().path("requestId").asText();
        decided(id, "RETURNED", 1, "Office is wrong");
        Map<String, Object> corrected = person("0703");
        corrected.put("office", "Baidoa regional office");
        assertEquals(204, call("PUT", "/v1/staff-requests/" + id, supervisor, corrected).status());
        assertEquals(1, approvals.resubmitted);
        outcome(id, "RETURNED", 1, "late copy of the old round");
        assertEquals("PENDING", call("GET", "/v1/staff-requests/" + id, supervisor, null)
                .body().path("status").asText());
        decided(id, "REJECTED", 2, "Not needed");
        assertEquals(0, accountsStored());
        assertEquals("BAD_STATUS", call("PUT", "/v1/staff-requests/" + id, supervisor, corrected).code());
    }

    @Test
    @Req("FR-UR-94")
    void cannotAskOutsideOwnArea() throws Exception {
        assertEquals("OUT_OF_SCOPE", ask(supervisor, person("0704")).code());
        String officer = signIn("officer", "R17", Scope.district("0703"));
        assertEquals(403, ask(officer, person("0703")).status());
        assertEquals(0, approvals.submitted.size());
    }

    @Test
    @Req("FR-UR-83")
    void nobodyRequestsARoleForThemselves() throws Exception {
        Map<String, Object> own = person("0703");
        own.put("entraObjectId", supervisorSubject);
        assertEquals("ACCOUNT_EXISTS", ask(supervisor, own).code());
    }

    @Test
    @Req("BR-ADM-03")
    void listsWhoHoldsARoleForOtherServices() throws Exception {
        String url = "/internal/role-holders?role=R13&level=DISTRICT&code=";
        assertEquals(1, call("GET", url + "0703", null, null, KEY).body().path("accounts").size());
        assertEquals(0, call("GET", url + "0704", null, null, KEY).body().path("accounts").size());
        signIn("regional", "R13", Scope.region("07"));
        assertEquals(2, call("GET", url + "0703", null, null, KEY).body().path("accounts").size());
        signIn("molfr", "MOLFR_ADM", Scope.NATIONAL);
        assertEquals(1, call("GET", "/internal/role-holders?role=MOLFR_ADM&level=NATIONAL&code=ALL",
                null, null, KEY).body().path("accounts").size());
        assertEquals(401, call("GET", url + "0703", null, null).status());
    }

    @Test
    @Req("FR-UR-94")
    void aDecisionTheApprovalServiceDidNotMakeIsRefused() throws Exception {
        String id = ask(supervisor, person("0703")).body().path("requestId").asText();
        assertEquals("NOT_CONFIRMED", outcome(id, "APPROVED", 1, null).code());
        assertEquals(0, accountsStored());
    }

    @Test
    @Req("FR-UR-94")
    void sendingAgainAfterALostReplyReusesTheRequest() throws Exception {
        approvals.lostReply = true;
        assertEquals(503, ask(supervisor, person("0703")).status());
        approvals.lostReply = false;
        Reply again = ask(supervisor, person("0703"));
        assertEquals(202, again.status(), again.body().toString());
        assertEquals(approvals.submitted.get(0), approvals.submitted.get(1));
        assertEquals(1, count("SELECT count(*) FROM auth.staff_request"));
    }

    @Test
    @Req("FR-UR-94")
    void aDecisionIsAppliedThoughTheReplyWasLost() throws Exception {
        approvals.lostReply = true;
        assertEquals(503, ask(supervisor, person("0703")).status());
        assertEquals(204, decided(approvals.submitted.get(0).toString(), "APPROVED", 1, null).status());
        assertEquals(1, accountsStored());
    }

    @Test
    @Req("FR-UR-94")
    void aDecisionOnACorrectionIsAppliedThoughTheReplyWasLost() throws Exception {
        String id = ask(supervisor, person("0703")).body().path("requestId").asText();
        decided(id, "RETURNED", 1, "Office is wrong");
        approvals.lostReply = true;
        assertEquals(503, call("PUT", "/v1/staff-requests/" + id, supervisor, person("0703")).status());
        assertEquals(204, decided(id, "APPROVED", 2, null).status());
        assertEquals(1, accountsStored());
    }

    @Test
    @Req("FR-UR-94")
    void aCorrectionWhoseReplyWasLostCanBeSentAgain() throws Exception {
        String id = ask(supervisor, person("0703")).body().path("requestId").asText();
        decided(id, "RETURNED", 1, "Office is wrong");
        approvals.lostReply = true;
        assertEquals(503, call("PUT", "/v1/staff-requests/" + id, supervisor, person("0703")).status());
        approvals.lostReply = false;
        assertEquals(204, call("PUT", "/v1/staff-requests/" + id, supervisor, person("0703")).status());
    }
}
