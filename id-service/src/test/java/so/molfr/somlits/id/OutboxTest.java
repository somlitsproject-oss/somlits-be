package so.molfr.somlits.id;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.platform.AuditOutbox;
import so.molfr.somlits.test.FakeAccess;
import so.molfr.somlits.test.ServiceTest;

@Import(FakeAccess.Config.class)
class OutboxTest extends ServiceTest {
    private static volatile int answer = 503;
    private static volatile int poisonAnswer = 204;
    private static volatile String batchReply; // null: answers a batch like any other call
    private static final java.util.concurrent.atomic.AtomicInteger BATCHES = new java.util.concurrent.atomic.AtomicInteger();
    private static final HttpServer AUDIT = start();

    @Autowired AuditClient audit;
    @Autowired AuditOutbox outbox;

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/internal/audit", exchange -> {
                boolean poison = new String(exchange.getRequestBody().readAllBytes()).contains("POISON");
                if (batchReply != null && exchange.getRequestURI().getPath().endsWith("/batch")) {
                    BATCHES.incrementAndGet();
                    byte[] reply = batchReply.getBytes();
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, reply.length);
                    exchange.getResponseBody().write(reply);
                } else {
                    exchange.sendResponseHeaders(poison ? poisonAnswer : answer, -1);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void auditService(DynamicPropertyRegistry registry) {
        registry.add("somlits.services.audit", () -> "http://localhost:" + AUDIT.getAddress().getPort());
    }

    @Override
    protected String tables() {
        return "identity.id_sequence, identity.id_issued";
    }

    @Test @Req({"FR-UR-105", "NFR-16"})
    void entriesWaitWhileTheAuditServiceIsDown() {
        audit.record(AuditEvent.of("TEST").record("THING", "1").build());
        answer = 503;
        assertEquals(0, outbox.relay());
        assertEquals(1, count("SELECT count(*) FROM outbox.audit_outbox"));
        answer = 204;
        assertEquals(1, outbox.relay());
        assertEquals(0, count("SELECT count(*) FROM outbox.audit_outbox"));
    }

    @Test @Req({"FR-UR-105", "NFR-16"})
    void entriesTheAuditServiceCannotTakeDoNotBlockLaterOnes() {
        answer = 204;
        for (int status : new int[] {500, 400}) {
            poisonAnswer = status;
            admin.execute("DELETE FROM outbox.audit_outbox");
            for (int i = 0; i < 100; i++) audit.record(AuditEvent.of("POISON").record("THING", i).build());
            audit.record(AuditEvent.of("TEST").record("THING", "good").build());
            assertEquals(1, outbox.relay() + outbox.relay(), "status " + status);
            assertEquals(100, count("SELECT count(*) FROM outbox.audit_outbox"), "refused entries are kept");
        }
    }

    @Test @Req("NFR-16")
    void aBacklogGoesOutInBatches() {
        for (int i = 0; i < 450; i++) audit.record(AuditEvent.of("TEST").record("THING", i).build());
        var refused = java.util.UUID.randomUUID();
        audit.record(AuditEvent.of("TEST").entryId(refused).record("THING", "refused").build());
        batchReply = "{\"refused\":[\"" + refused + "\"]}";
        BATCHES.set(0);
        try {
            assertEquals(450, outbox.relay());
            org.junit.jupiter.api.Assertions.assertTrue(BATCHES.get() <= 3, "batches: " + BATCHES.get());
            assertEquals(1, count("SELECT count(*) FROM outbox.audit_outbox"), "a refused entry is kept");
        } finally {
            batchReply = null;
        }
    }
}
