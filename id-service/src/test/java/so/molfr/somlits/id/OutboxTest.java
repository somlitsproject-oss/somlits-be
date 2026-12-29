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
    private static final HttpServer AUDIT = start();

    @Autowired AuditClient audit;
    @Autowired AuditOutbox outbox;

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/internal/audit", exchange -> {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(answer, -1);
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
}
