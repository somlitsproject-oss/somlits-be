package so.molfr.somlits.sync.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.HelloRequest;
import so.molfr.somlits.sync.model.KeyRequest;
import so.molfr.somlits.sync.model.KeyResult;
import so.molfr.somlits.sync.model.Limits;
import so.molfr.somlits.sync.model.Receipts;
import so.molfr.somlits.sync.model.ResultPage;
import so.molfr.somlits.sync.service.BatchService;
import so.molfr.somlits.sync.service.PackService;
import so.molfr.somlits.sync.service.TabletService;

/** For the Officer Portal app. Every call after the key is registered is signed by the tablet. */
@RestController
public class TabletController {
    private static final int MAX_HELLO_BYTES = 10_000;
    private static final int MAX_BATCH_BYTES = 3 * 1024 * 1024; // 2 MB of records, encrypted and in base64

    private final TabletService tablets;
    private final BatchService batches;
    private final PackService packs;
    private final ObjectMapper json;

    public TabletController(TabletService tablets, BatchService batches, PackService packs,
                            ObjectMapper json) {
        this.tablets = tablets;
        this.batches = batches;
        this.packs = packs;
        this.json = json;
    }

    @PostMapping("/v1/tablets/{number}/key")
    public KeyResult key(@PathVariable String number, @RequestBody KeyRequest request) {
        return tablets.registerKey(number, request);
    }

    @PostMapping("/v1/sync/hello")
    public Limits hello(@RequestHeader("X-Device-Id") String number,
                        @RequestHeader(value = "X-Signature", required = false) String signature,
                        HttpServletRequest request) {
        byte[] body = body(request, MAX_HELLO_BYTES);
        Device device = check(number, signature, body, request);
        return tablets.hello(device, read(body, HelloRequest.class));
    }

    @PostMapping("/v1/sync/batches")
    public Receipts batch(@RequestHeader("X-Device-Id") String number,
                          @RequestHeader(value = "X-Signature", required = false) String signature,
                          @RequestHeader(value = "X-App-Version", defaultValue = "0") int appVersion,
                          HttpServletRequest request) {
        byte[] body = body(request, MAX_BATCH_BYTES);
        return batches.receive(check(number, signature, body, request), body, appVersion);
    }

    @GetMapping("/v1/sync/results")
    public ResultPage results(@RequestHeader("X-Device-Id") String number,
                              @RequestHeader(value = "X-Signature", required = false) String signature,
                              @RequestParam(defaultValue = "0") long after, HttpServletRequest request) {
        Device device = check(number, signature, new byte[0], request);
        return tablets.results(device, after);
    }

    @GetMapping("/v1/sync/pack/{source}")
    public JsonNode pack(@PathVariable String source, @RequestHeader("X-Device-Id") String number,
                         @RequestHeader(value = "X-Signature", required = false) String signature,
                         @RequestParam(defaultValue = "") String cursor, HttpServletRequest request) {
        Device device = check(number, signature, new byte[0], request);
        return packs.changes(device, source, cursor);
    }

    /** Stops at the limit, so a huge body is never held in memory. */
    private static byte[] body(HttpServletRequest request, int limit) {
        byte[] body;
        try {
            body = request.getInputStream().readNBytes(limit + 1);
        } catch (IOException e) {
            throw new SyncException("BAD_VALUE", 422, "The body cannot be read");
        }
        if (body.length > limit) {
            throw new SyncException("TOO_LARGE", 413, "The request is too large");
        }
        return body;
    }

    private Device check(String number, String signature, byte[] body, HttpServletRequest request) {
        String path = request.getRequestURI();
        if (request.getQueryString() != null) {
            path = path + "?" + request.getQueryString();
        }
        return tablets.check(number, signature, request.getMethod(), path, body);
    }

    private <T> T read(byte[] body, Class<T> type) {
        try {
            return json.readValue(body, type);
        } catch (IOException e) {
            throw new SyncException("BAD_VALUE", 422, "The body cannot be read");
        }
    }
}
