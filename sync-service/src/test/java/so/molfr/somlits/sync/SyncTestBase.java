package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.sync.client.DeviceManagement;
import so.molfr.somlits.sync.client.DeviceNumbers;
import so.molfr.somlits.sync.client.LateNotices;
import so.molfr.somlits.sync.client.OwnerModules;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;
import so.molfr.somlits.test.FakeAccess;
import so.molfr.somlits.test.ServiceTest;
import so.molfr.somlits.test.TestDatabase;

/** Officers, tablets with real keys, and stand-ins for the services around this one. */
@Import({FakeAccess.Config.class, SyncTestBase.Neighbours.class})
@TestPropertySource(properties = {"somlits.sync.job-delay=PT1H", "somlits.sync.require-encryption=false"})
abstract class SyncTestBase extends ServiceTest {
    static final String[] KEY = {"X-Internal-Key", "local-only-internal-key-not-for-production"};
    static final Instant NOW = Instant.parse("2027-01-07T07:00:00Z");

    /** Tests reuse the development RSA key as the batch key. */
    @DynamicPropertySource
    static void batchKey(DynamicPropertyRegistry registry) {
        String key = TestDatabase.properties().get("SOMLITS_TOKEN_PRIVATE_KEY");
        registry.add("SOMLITS_SYNC_BATCH_KEY", () -> key);
    }

    static class Numbers implements DeviceNumbers {
        int last;

        @Override
        public String next(String requestKey, String issuedBy) {
            last++;
            return String.format("TAB-%04d", last);
        }
    }

    static class Management implements DeviceManagement {
        final List<String> wiped = new ArrayList<>();

        @Override
        public String enrolmentCode(String deviceNumber) {
            return "enrol-" + deviceNumber;
        }

        @Override
        public void lockAndWipe(String deviceNumber) {
            wiped.add(deviceNumber);
        }
    }

    /** Stands in for registry, animal and health, which are not built. */
    static class Owners implements OwnerModules {
        final List<Delivery> delivered = new ArrayList<>();
        final Map<UUID, OwnerAnswer> answers = new HashMap<>();
        final Set<String> down = new HashSet<>();
        String lastChanges;
        int numbers;

        @Override
        public boolean knows(String source) {
            return source.equals("registry") || source.equals("health");
        }

        @Override
        public synchronized OwnerAnswer deliver(String source, Delivery delivery) {
            if (down.contains(source)) {
                throw new IllegalStateException(source + " is down");
            }
            delivered.add(delivery);
            if (answers.containsKey(delivery.getSyncId())) {
                return answers.get(delivery.getSyncId());
            }
            numbers++;
            return new OwnerAnswer("ACCEPTED", "NUM-" + numbers, null, null);
        }

        @Override
        public JsonNode changes(String source, String district, String cursor, int limit) {
            lastChanges = source + " " + district + " " + cursor + " " + limit;
            return JsonNodeFactory.instance.objectNode().put("cursor", "c2").put("district", district);
        }
    }

    static class Notices implements LateNotices {
        final List<String> sent = new ArrayList<>();

        @Override
        public void lateTablet(String device, UUID officerId, String district, Instant lastSyncAt) {
            sent.add(device + " " + district);
        }
    }

    static class Settings extends RemoteSettings {
        final Map<String, String> values = new HashMap<>();

        Settings(Clock clock) {
            super("http://localhost:1", KEY[1], clock);
        }

        @Override
        public int number(Key<Integer> key) {
            return Integer.parseInt(values.getOrDefault(key.name(), key.fallback()));
        }

        @Override
        public Optional<String> stateOfRegion(String regionCode) {
            return Optional.empty();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Neighbours {
        @Bean @Primary Numbers numbers() { return new Numbers(); }
        @Bean @Primary Management management() { return new Management(); }
        @Bean @Primary Owners owners() { return new Owners(); }
        @Bean @Primary Notices notices() { return new Notices(); }
        @Bean @Primary Settings fakeSettings(Clock clock) { return new Settings(clock); }
    }

    static class Tablet {
        String number;
        Staff officer;
        KeyPair keys;

        /** TMP numbers carry the device number without the "AB-". */
        String tmp(int sequence) {
            return String.format("TMP-T%s-%06d", number.substring(4), sequence);
        }
    }

    @Autowired FakeAccess users;
    @Autowired Numbers numbers;
    @Autowired Management management;
    @Autowired Owners owners;
    @Autowired Notices notices;
    @Autowired Settings settings;

    Staff manager;
    Staff officer;

    @Override
    protected String tables() {
        return "sync.device, sync.device_history, sync.receipt, sync.content, sync.rejected_content, "
                + "sync.queue, sync.work, sync.tmp_link";
    }

    @BeforeEach
    void people() {
        clock.fix(NOW);
        management.wiped.clear();
        notices.sent.clear();
        settings.values.clear();
        owners.delivered.clear();
        owners.answers.clear();
        owners.down.clear();
        owners.numbers = 0;
        manager = users.add("R21", Scope.NATIONAL, clock.instant());
        officer = users.add("R03", Scope.district("0703"), clock.instant());
    }

    /** The clock is frozen, so moving time means freezing it again later. */
    void later(Duration time) {
        clock.fix(clock.instant().plus(time));
    }

    /** The administrator moves the tablet; the next officer registers their own key on it. */
    void handOver(Tablet tablet, Staff next) throws Exception {
        assertEquals(200, assign(tablet.number, next, "0703").status());
        tablet.officer = next;
        tablet.keys = newKeys();
        assertEquals(200, registerKey(tablet.number, next, tablet.keys).status());
    }

    String addTablet(String serial) throws Exception {
        Reply reply = call("POST", "/v1/devices", manager.token(), Map.of("serial", serial, "model", "Test Tab"));
        assertEquals(201, reply.status(), reply.body().toString());
        return reply.body().path("number").asText();
    }

    Reply admin(String number, String action, Object body) throws Exception {
        return call("POST", "/v1/devices/" + number + "/" + action, manager.token(), body);
    }

    Reply assign(String number, Staff to, String district) throws Exception {
        return admin(number, "assign", Map.of("officerId", to.id(), "district", district));
    }

    Reply registerKey(String number, Staff by, KeyPair keys) throws Exception {
        String publicKey = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
        return call("POST", "/v1/tablets/" + number + "/key", by.token(), Map.of("publicKey", publicKey));
    }

    static KeyPair newKeys() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    /** Added, enrolled, assigned to the officer in district 0703 and keyed. */
    Tablet activeTablet(Staff to) throws Exception {
        Tablet tablet = new Tablet();
        tablet.number = addTablet("SER-" + to.id());
        tablet.officer = to;
        tablet.keys = newKeys();
        assertEquals(200, admin(tablet.number, "enrol", Map.of()).status());
        assertEquals(200, assign(tablet.number, to, "0703").status());
        assertEquals(200, registerKey(tablet.number, to, tablet.keys).status());
        return tablet;
    }

    static String signature(KeyPair keys, String method, String url, String body) throws GeneralSecurityException {
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(keys.getPrivate());
        signer.update((method + " " + url + "\n" + body).getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }

    /** A call as the tablet app makes it: the officer's token and the tablet's signature. */
    Reply fromTablet(Tablet tablet, String method, String url, Object body, String... headers) throws Exception {
        String text = "";
        if (body != null) {
            text = json.writeValueAsString(body);
        }
        List<String> all = new ArrayList<>(List.of("X-Device-Id", tablet.number,
                "X-Signature", signature(tablet.keys, method, url, text)));
        all.addAll(List.of(headers));
        return call(method, url, tablet.officer.token(), body, all.toArray(new String[0]));
    }

    Reply hello(Tablet tablet, int appVersion, int waiting) throws Exception {
        return fromTablet(tablet, "POST", "/v1/sync/hello",
                Map.of("appVersion", appVersion, "deviceTime", clock.instant().toString(), "waiting", waiting));
    }

    Map<String, Object> record(UUID syncId, String type) {
        Map<String, Object> record = new HashMap<>();
        record.put("syncId", syncId.toString());
        record.put("type", type);
        record.put("officerId", officer.id().toString());
        record.put("capturedAt", NOW.minusSeconds(3600).toString());
        record.put("payload", Map.of("note", "x"));
        return record;
    }

    @SafeVarargs
    final Reply upload(Tablet tablet, Map<String, Object>... records) throws Exception {
        return fromTablet(tablet, "POST", "/v1/sync/batches", Map.of("records", List.of(records)));
    }

    long audited(String action) {
        return count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ?", "%\"" + action + "\"%");
    }
}
