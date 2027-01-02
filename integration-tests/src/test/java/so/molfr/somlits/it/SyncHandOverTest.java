package so.molfr.somlits.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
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
 * Auth, the ID service and sync running together over real HTTP. The registry, which is not built, is a stub that
 * answers like an owning module; Entra ID is stood in for by test tokens.
 */
class SyncHandOverTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final List<JsonNode> DELIVERED = new CopyOnWriteArrayList<>();

    private static HttpServer registry;
    private static ConfigurableApplicationContext auth;
    private static ConfigurableApplicationContext id;
    private static ConfigurableApplicationContext sync;
    private static String syncUrl;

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
        int idPort = freePort();
        int syncPort = freePort();
        syncUrl = "http://localhost:" + syncPort;
        registry = registry();
        Map<String, String> database = TestDatabase.properties();
        auth = run("so.molfr.somlits.auth.AuthApplication", "auth-service", authPort, database,
                "--somlits.services.id=http://localhost:" + idPort);
        id = run("so.molfr.somlits.id.IdApplication", "id-service", idPort, database);
        sync = run("so.molfr.somlits.sync.SyncApplication", "sync-service", syncPort, database,
                "--somlits.services.auth=http://localhost:" + authPort,
                "--somlits.services.id=http://localhost:" + idPort,
                "--somlits.sync.job-delay=PT0.2S",
                "--somlits.sync.owners.registry=http://localhost:" + registry.getAddress().getPort(),
                "--SOMLITS_SYNC_BATCH_KEY=" + database.get("SOMLITS_TOKEN_PRIVATE_KEY"));
    }

    @AfterAll
    static void stop() {
        for (ConfigurableApplicationContext service : new ConfigurableApplicationContext[] {sync, id, auth}) {
            if (service != null) {
                service.close();
            }
        }
        if (registry != null) {
            registry.stop(0);
        }
    }

    @Test
    @Req({"FR-UR-43", "FR-UR-86", "US-SYN-01"})
    void aRecordGoesFromAnEnrolledTabletToItsModuleAndBack() throws Exception {
        String manager = account("sync-admin", "R21", "NATIONAL", "ALL");
        account("sync-officer", "R03", "DISTRICT", "0703");
        UUID officerId = TestDatabase.admin().queryForObject(
                "SELECT account_id FROM auth.auth_account WHERE external_subject = 'sync-officer'", UUID.class);
        String officer = token("sync-officer");

        String number = send("POST", "/v1/devices", manager, Map.of("serial", "E2E-1", "model", "Tab"), 201)
                .path("number").asText();
        assertTrue(number.matches("TAB-\\d{4}"), number);
        send("POST", "/v1/devices/" + number + "/enrol", manager, Map.of(), 200);
        send("POST", "/v1/devices/" + number + "/assign", manager,
                Map.of("officerId", officerId, "district", "0703"), 200);

        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair keys = generator.generateKeyPair();
        String batchKey = send("POST", "/v1/tablets/" + number + "/key", officer,
                Map.of("publicKey", Base64.getEncoder().encodeToString(keys.getPublic().getEncoded())), 200)
                .path("batchKey").asText();

        String temp = "TMP-T" + number.substring(4) + "-000001";
        Map<String, Object> record = Map.of("syncId", UUID.randomUUID(), "type", "registry.owner",
                "officerId", officerId,
                "capturedAt", Instant.now().toString(), "tempNumber", temp, "payload", Map.of("name", "x"));
        String batch = JSON.writeValueAsString(encrypt(batchKey, Map.of("records", List.of(record))));
        JsonNode receipts = fromTablet(officer, number, keys, "POST", "/v1/sync/batches", batch);
        assertEquals("PENDING", receipts.path("receipts").get(0).path("status").asText(), receipts.toString());

        JsonNode result = awaitResult(officer, number, keys);
        assertEquals("SYNCED", result.path("status").asText(), result.toString());
        assertEquals("REG-0001", result.path("permanentNumber").asText());
        assertEquals(1, DELIVERED.size());
        assertEquals(officerId.toString(), DELIVERED.get(0).path("officerId").asText());
        assertEquals("0703", DELIVERED.get(0).path("district").asText());
        assertEquals("x", DELIVERED.get(0).path("record").path("payload").path("name").asText());
    }

    private static JsonNode awaitResult(String token, String number, KeyPair keys) throws Exception {
        Instant end = Instant.now().plusSeconds(30);
        while (Instant.now().isBefore(end)) {
            JsonNode page = fromTablet(token, number, keys, "GET", "/v1/sync/results?after=0", "");
            if (!page.path("items").isEmpty()) {
                return page.path("items").get(0);
            }
            Thread.sleep(200);
        }
        return fail("no result arrived");
    }

    private static Map<String, String> encrypt(String batchKey, Object batch) throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] aesKey = new byte[32];
        byte[] iv = new byte[12];
        random.nextBytes(aesKey);
        random.nextBytes(iv);
        PublicKey server = KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(batchKey)));
        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.ENCRYPT_MODE, server, new OAEPParameterSpec("SHA-256", "MGF1",
                MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
        Base64.Encoder base64 = Base64.getEncoder();
        return Map.of("key", base64.encodeToString(rsa.doFinal(aesKey)), "iv", base64.encodeToString(iv),
                "data", base64.encodeToString(aes.doFinal(JSON.writeValueAsBytes(batch))));
    }

    private static JsonNode fromTablet(String token, String number, KeyPair keys, String method, String path,
                                       String body) throws Exception {
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(keys.getPrivate());
        signer.update((method + " " + path + "\n" + body).getBytes(StandardCharsets.UTF_8));
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.noBody();
        if (!body.isEmpty()) {
            publisher = HttpRequest.BodyPublishers.ofString(body);
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(syncUrl + path))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .header("X-Device-Id", number)
                .header("X-Signature", Base64.getEncoder().encodeToString(signer.sign()))
                .method(method, publisher).build();
        return answer(request, 200);
    }

    private static JsonNode send(String method, String path, String token, Object body, int expected)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(syncUrl + path))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build();
        return answer(request, expected);
    }

    private static JsonNode answer(HttpRequest request, int expected) throws Exception {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), request.uri() + " " + response.body());
        return JSON.readTree(response.body());
    }

    /** What Entra ID and the auth service's own screens would have set up. */
    private static String account(String subject, String role, String level, String code) {
        UUID accountId = UUID.randomUUID();
        TestDatabase.admin().update("INSERT INTO auth.auth_account (account_id, kind, external_issuer, "
                + "external_subject, status, created_at) VALUES (?, 'STAFF', ?, ?, 'ACTIVE', now())",
                accountId, DevStaff.ISSUER, subject);
        TestDatabase.admin().update("INSERT INTO auth.role_assignment (assignment_id, account_id, role_code, "
                + "scope_level, scope_code, valid_from) VALUES (?, ?, ?, ?, ?, now())",
                UUID.randomUUID(), accountId, role, level, code);
        return token(subject);
    }

    private static String token(String subject) {
        return DevStaff.token(subject, Instant.now(), true);
    }

    /** Takes a record as the registry will: a number back for each one accepted. */
    private static HttpServer registry() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/internal/sync-records", exchange -> {
            DELIVERED.add(JSON.readTree(exchange.getRequestBody()));
            byte[] body = "{\"outcome\":\"ACCEPTED\",\"permanentNumber\":\"REG-0001\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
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
                .initializers(context -> AccountApprovalTest.noSms((ConfigurableApplicationContext) context, mainClass))
                .run(args.toArray(new String[0]));
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
