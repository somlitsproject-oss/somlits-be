package so.molfr.somlits.auth.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.common.ApiException;

class RemoteStaffNumbersTest {
    @Test
    void asksTheIdServiceForAStaffNumber() throws IOException {
        var seen = new ArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/ids", x -> {
            seen.add(x.getRequestHeaders().getFirst("Idempotency-Key"));
            seen.add(x.getRequestHeaders().getFirst("X-Internal-Key"));
            seen.add(new String(x.getRequestBody().readAllBytes()));
            byte[] body = "{\"kind\":\"STAFF\",\"value\":\"STF-000007\"}".getBytes();
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(201, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            assertEquals("STF-000007", new RemoteStaffNumbers(url, "k").next("staff:1", "admin"));
            assertEquals("staff:1", seen.get(0));
            assertEquals("k", seen.get(1));
            assertTrue(seen.get(2).contains("STAFF") && seen.get(2).contains("admin"));
        } finally {
            server.stop(0);
        }
        var e = assertThrows(ApiException.class, () -> new RemoteStaffNumbers(url, "k").next("staff:1", "admin"));
        assertTrue(e.getMessage().contains("try again"));
    }
}
