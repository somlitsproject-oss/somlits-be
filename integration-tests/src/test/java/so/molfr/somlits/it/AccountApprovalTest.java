package so.molfr.somlits.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.platform.StaffIssuer;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.test.TestDatabase;

/**
 * Auth and approval running together, talking over real HTTP with their real clients. Only Entra ID
 * (test tokens), the ID service (a stub) and SMS are stood in for.
 */
class AccountApprovalTest {
    private static final String KEY = "local-only-internal-key-not-for-production";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static HttpServer ids;
    private static ConfigurableApplicationContext auth;
    private static ConfigurableApplicationContext approval;
    private static String authUrl;
    private static String approvalUrl;

    @Configuration(proxyBeanMethods = false)
    static class Entra {
        @Bean
        StaffIssuer staffIssuer() {
            return DevStaff.issuer(Clock.systemUTC());
        }
    }

    @BeforeAll
    static void start() throws Exception {
        int authPort = freePort();
        int approvalPort = freePort();
        authUrl = "http://localhost:" + authPort;
        approvalUrl = "http://localhost:" + approvalPort;
        ids = idService();
        Map<String, String> database = TestDatabase.properties();
        auth = run("so.molfr.somlits.auth.AuthApplication", "auth-service", authPort, database,
                "--somlits.services.id=http://localhost:" + ids.getAddress().getPort(),
                "--somlits.services.approval=" + approvalUrl);
        approval = run("so.molfr.somlits.approval.ApprovalApplication", "approval-service", approvalPort,
                database, "--somlits.services.auth=" + authUrl, "--somlits.approval.job-delay=PT0.2S");
    }

    @AfterAll
    static void stop() {
        if (approval != null) {
            approval.close();
        }
        if (auth != null) {
            auth.close();
        }
        if (ids != null) {
            ids.stop(0);
        }
    }

    @Test
    @Req({"FR-UR-94", "BR-ADM-03"})
    void anAccountIsAskedForReturnedCorrectedAndApproved() throws Exception {
        String admin = firstAdministrator();
        JsonNode second = post(authUrl, "/v1/users", admin,
                person("second", "R21", "NATIONAL", "ALL", "+252615550002"), 201);
        post(authUrl, "/v1/users", admin,
                person("supervisor", "R13", "DISTRICT", "0703", "+252615550003"), 201);
        String supervisorToken = token("supervisor");
        String secondId = second.path("accountId").asText();

        // auth -> approval: submit
        Map<String, Object> newcomer = person("newcomer", "R13", "DISTRICT", "0703", "+252615550004");
        String request = post(authUrl, "/v1/staff-requests", supervisorToken, newcomer, 202)
                .path("requestId").asText();
        // approval -> auth: who the caller is
        JsonNode tasks = send("GET", approvalUrl + "/v1/approvals/tasks", admin, null, 200);
        assertEquals(1, tasks.path("items").size(), tasks.toString());
        String approvalId = tasks.path("items").get(0).path("requestId").asText();
        // a made-up outcome: auth -> approval: status
        String forged = JSON.writeValueAsString(Map.of("requestId", approvalId, "subjectId", request,
                "round", 1, "result", "APPROVED"));
        HttpRequest fake = HttpRequest.newBuilder(URI.create(authUrl + "/internal/approval-outcomes"))
                .header("Content-Type", "application/json").header("X-Internal-Key", KEY)
                .POST(HttpRequest.BodyPublishers.ofString(forged)).build();
        assertEquals(409, HTTP.send(fake, HttpResponse.BodyHandlers.ofString()).statusCode());
        // approval -> auth: who holds the role
        send("POST", approvalUrl + "/v1/approvals/" + approvalId + "/reassign", admin,
                Map.of("accountId", secondId, "roleCode", "R21", "reason", "On leave"), 204);
        // approval -> auth: deliver the outcome; auth -> approval: confirm it
        decide(approvalId, token("second"), "RETURN", "Office is wrong");
        awaitStatus(request, supervisorToken, "RETURNED");
        // auth -> approval: resubmit
        newcomer.put("office", "Baidoa regional office");
        send("PUT", authUrl + "/v1/staff-requests/" + request, supervisorToken, newcomer, 204);
        decide(approvalId, admin, "APPROVE", null);
        JsonNode done = awaitStatus(request, supervisorToken, "APPROVED");
        assertEquals(false, done.path("accountId").asText().isBlank(), done.toString());
    }

    private static void decide(String approvalId, String token, String choice, String reason) throws Exception {
        String body = "{\"choice\":\"" + choice + "\"}";
        if (reason != null) {
            body = JSON.writeValueAsString(Map.of("choice", choice, "reason", reason));
        }
        send("POST", approvalUrl + "/v1/approvals/" + approvalId + "/decision", token, JSON.readTree(body), 200);
    }

    private static JsonNode awaitStatus(String request, String token, String wanted) throws Exception {
        Instant end = Instant.now().plusSeconds(30);
        JsonNode view = null;
        while (Instant.now().isBefore(end)) {
            view = send("GET", authUrl + "/v1/staff-requests/" + request, token, null, 200);
            if (view.path("status").asText().equals(wanted)) {
                return view;
            }
            Thread.sleep(200);
        }
        return fail("never became " + wanted + ": " + view);
    }

    /** Entra ID would know this person; the row is what the first start of auth would write. */
    private static String firstAdministrator() {
        UUID id = UUID.randomUUID();
        TestDatabase.admin().update("INSERT INTO auth.auth_account (account_id, kind, external_issuer, "
                + "external_subject, status, created_at) VALUES (?, 'STAFF', ?, 'admin', 'ACTIVE', now())",
                id, DevStaff.ISSUER);
        TestDatabase.admin().update("INSERT INTO auth.role_assignment (assignment_id, account_id, role_code, "
                + "scope_level, scope_code, valid_from) VALUES (?, ?, 'R21', 'NATIONAL', 'ALL', now())",
                UUID.randomUUID(), id);
        return token("admin");
    }

    private static String token(String subject) {
        return DevStaff.token(subject, Instant.now(), true);
    }

    private static Map<String, Object> person(String signIn, String role, String level, String code, String phone) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("fullName", "Test Person");
        body.put("nationalId", "NID-" + signIn);
        body.put("phone", phone);
        body.put("office", "Baidoa district office");
        body.put("job", "Officer");
        body.put("entraObjectId", signIn);
        body.put("roles", List.of(Map.of("roleCode", role, "scopeLevel", level, "scopeCode", code)));
        return body;
    }

    private static JsonNode post(String base, String path, String token, Object body, int expected)
            throws Exception {
        return send("POST", base + path, token, body, expected);
    }

    private static JsonNode send(String method, String url, String token, Object body, int expected)
            throws Exception {
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.noBody();
        if (body != null) {
            publisher = HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json").method(method, publisher).build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), method + " " + url + " " + response.body());
        if (response.body().isBlank()) {
            return JSON.createObjectNode();
        }
        return JSON.readTree(response.body());
    }

    /** Starts a service with its own application.yml. */
    private static ConfigurableApplicationContext run(String mainClass, String module, int port,
            Map<String, String> database, String... extra) throws ClassNotFoundException {
        List<String> args = new ArrayList<>();
        args.add("--server.port=" + port);
        args.add("--spring.config.location=file:../" + module + "/target/classes/application.yml");
        for (Map.Entry<String, String> property : database.entrySet()) {
            args.add("--" + property.getKey() + "=" + property.getValue());
        }
        args.add("--somlits.services.settings=http://localhost:1");
        args.add("--somlits.services.audit=http://localhost:1");
        args.addAll(List.of(extra));
        return new SpringApplicationBuilder(Class.forName(mainClass), Entra.class)
                .initializers(context -> noSms((ConfigurableApplicationContext) context, mainClass))
                .run(args.toArray(new String[0]));
    }

    /** Auth needs an SMS sender and there is none yet. Its class is only known at run time. */
    private static void noSms(ConfigurableApplicationContext context, String mainClass) {
        if (!mainClass.endsWith("AuthApplication")) {
            return;
        }
        try {
            Class<?> type = Class.forName("so.molfr.somlits.auth.client.SmsSender");
            Object sender = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                    (proxy, method, arguments) -> null);
            context.getBeanFactory().registerSingleton("noSms", sender);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer idService() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        AtomicInteger next = new AtomicInteger();
        server.createContext("/internal/ids", exchange -> {
            byte[] body = ("{\"value\":\"STF-" + next.incrementAndGet() + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
