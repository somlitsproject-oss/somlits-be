package so.molfr.somlits.approval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import so.molfr.somlits.approval.client.NoticeClient;
import so.molfr.somlits.approval.client.OutcomeSender;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.FakeAccess;
import so.molfr.somlits.test.ServiceTest;

/** Users, a second approval type with three levels, and fakes for the services around this one. */
@Import({FakeAccess.Config.class, ApprovalTestBase.Neighbours.class})
@TestPropertySource(properties = "somlits.approval.job-delay=PT1H")
abstract class ApprovalTestBase extends ServiceTest {
    static final String[] KEY = {"X-Internal-Key", "local-only-internal-key-not-for-production"};
    /** Thursday 7 January 2027, 10:00 in Mogadishu. */
    static final Instant THURSDAY = Instant.parse("2027-01-07T07:00:00Z");

    static class Sender implements OutcomeSender {
        final List<String> sent = new ArrayList<>();
        boolean down;

        @Override
        public void send(String ownerService, String body) {
            if (down) {
                throw new IllegalStateException("owner is down");
            }
            sent.add(ownerService + " " + body);
        }
    }

    static class Notices implements NoticeClient {
        final List<String> sent = new ArrayList<>();

        @Override
        public synchronized void send(String kind, UUID requestId, String roleCode, String scopeCode, UUID accountId) {
            sent.add(kind + " " + requestId + " " + roleCode);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Neighbours {
        @Bean @Primary Sender sender() { return new Sender(); }
        @Bean @Primary Notices notices() { return new Notices(); }
        @Bean @Primary FakeSettings fakeSettings(so.molfr.somlits.approval.client.RemoteSettings real) {
            return new FakeSettings(real);
        }
    }

    @Autowired FakeAccess users;
    @Autowired Sender sender;
    @Autowired Notices notices;
    @Autowired FakeSettings settings;

    Staff requester;
    Staff admin;
    Staff secondAdmin;

    @Override
    protected String tables() {
        return "approval.request, approval.decision, approval.history, approval.open_request, "
                + "approval.assignment, approval.request_key, approval.outcome_outbox";
    }

    @BeforeEach
    void people() {
        clock.fix(THURSDAY);
        sender.sent.clear();
        sender.down = false;
        notices.sent.clear();
        settings.values.clear();
        requester = user("R13", Scope.district("0703"));
        admin = user("R21", Scope.NATIONAL);
        secondAdmin = user("R21", Scope.NATIONAL);
        admin().update("INSERT INTO approval.approval_type VALUES ('T1', 'Test type', 'test', 5, false, 1, false) "
                + "ON CONFLICT DO NOTHING");
        admin().update("INSERT INTO approval.type_choice VALUES ('T1','APPROVE','APPROVED',false), "
                + "('T1','RETURN','RETURNED',true), ('T1','REJECT','REJECTED',true) ON CONFLICT DO NOTHING");
        admin().update("DELETE FROM approval.route WHERE type_code = 'T1'");
        admin().update("INSERT INTO approval.route VALUES ('T1','PRIMARY','R13','DISTRICT',NULL), "
                + "('T1','SECONDARY','R29','REGION',NULL), ('T1','ADMIN','MOLFR_ADM','NATIONAL',NULL)");
    }

    org.springframework.jdbc.core.JdbcTemplate admin() {
        return super.admin;
    }

    /** The clock is frozen, so moving time means freezing it again later. */
    void later(java.time.Duration time) {
        clock.fix(clock.instant().plus(time));
    }

    Staff user(String role, Scope scope) {
        return users.add(role, scope, clock.instant());
    }

    /** A request as another service would send it. */
    Map<String, Object> request(String type, String key, Staff by) {
        Map<String, Object> body = new HashMap<>();
        body.put("requestKey", key);
        body.put("typeCode", type);
        body.put("requesterId", by.id());
        body.put("subjectType", "STAFF_REQUEST");
        body.put("subjectId", "subject-" + key);
        body.put("districtCode", "0703");
        return body;
    }

    static Map<String, Object> check(String rule, boolean passed) {
        return Map.of("rule", rule, "passed", passed);
    }

    /** Sends one request and returns its result row. */
    com.fasterxml.jackson.databind.JsonNode send(Map<String, Object> request) throws Exception {
        Reply reply = call("POST", "/internal/approvals", null, Map.of("requests", List.of(request)), KEY);
        assertEquals(200, reply.status(), reply.body().toString());
        return reply.body().path("results").get(0);
    }

    String create(String type, String key) throws Exception {
        return send(request(type, key, requester)).path("requestId").asText();
    }

    Reply decide(String id, Staff by, String choice, String... reasonAndOverride) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("choice", choice);
        if (reasonAndOverride.length > 0) {
            body.put("reason", reasonAndOverride[0]);
        }
        if (reasonAndOverride.length > 1) {
            body.put("overrideReason", reasonAndOverride[1]);
        }
        return call("POST", "/v1/approvals/" + id + "/decision", by.token(), body);
    }

    Reply tasks(Staff by) throws Exception {
        return call("GET", "/v1/approvals/tasks", by.token(), null);
    }

    String status(String id) throws Exception {
        return call("GET", "/internal/approvals/" + id, null, null, KEY).body().path("status").asText();
    }

    long audited(String action) {
        return count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ?", "%\"" + action + "\"%");
    }
}
