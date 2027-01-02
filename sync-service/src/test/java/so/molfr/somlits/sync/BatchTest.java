package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.security.SecureRandom;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.sync.util.BatchCrypto;

class BatchTest extends SyncTestBase {
    @org.springframework.beans.factory.annotation.Autowired BatchCrypto crypto;

    private String status(Reply reply, int index) {
        return reply.body().path("receipts").get(index).path("status").asText();
    }

    private String code(Reply reply, int index) {
        return reply.body().path("receipts").get(index).path("code").asText();
    }

    @Test
    @Req("FR-UR-43")
    void theSameBatchTwiceCreatesNothingNew() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> one = record(UUID.randomUUID(), "registry.owner");
        Map<String, Object> two = record(UUID.randomUUID(), "health.report");
        Reply first = upload(tablet, one, two);
        assertEquals(200, first.status(), first.body().toString());
        assertEquals("PENDING", status(first, 0));
        Reply again = upload(tablet, one, two);
        assertEquals("PENDING", status(again, 1));
        assertEquals(2, count("SELECT count(*) FROM sync.receipt"));
        assertEquals(2, count("SELECT count(*) FROM sync.queue"));
        assertEquals(1, count("SELECT count(*) FROM sync.work"));
    }

    @Test
    @Req("FR-UR-43")
    void theSameSyncIdWithOtherContentIsRefused() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> one = record(UUID.randomUUID(), "registry.owner");
        upload(tablet, one);
        one.put("payload", Map.of("note", "changed"));
        assertEquals("KEY_REUSED", code(upload(tablet, one), 0));
        assertEquals(1, count("SELECT count(*) FROM sync.content"));
    }

    @Test
    @Req("BR-OFF-01")
    void aBadRecordIsRefusedWithoutStoppingTheOthers() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> noTime = record(UUID.randomUUID(), "registry.owner");
        noTime.remove("capturedAt");
        Map<String, Object> unknown = record(UUID.randomUUID(), "nothing.here");
        Map<String, Object> otherTablet = record(UUID.randomUUID(), "registry.owner");
        otherTablet.put("tempNumber", "TMP-T9999-000001");
        Map<String, Object> good = record(UUID.randomUUID(), "registry.owner");
        good.put("tempNumber", tablet.tmp(1));
        Reply reply = upload(tablet, noTime, unknown, otherTablet, good);
        assertEquals("BAD_VALUE", code(reply, 0));
        assertEquals("UNKNOWN_TYPE", code(reply, 1));
        assertEquals("BAD_TMP", code(reply, 2));
        assertEquals("PENDING", status(reply, 3));
        assertEquals(1, count("SELECT count(*) FROM sync.receipt"));
    }

    @Test
    @Req("US-SYN-01")
    void aBatchHasAtMost500RecordsAnd2Megabytes() throws Exception {
        Tablet tablet = activeTablet(officer);
        assertEquals("BAD_VALUE", upload(tablet).code());
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            many.add(record(UUID.randomUUID(), "registry.owner"));
        }
        assertEquals("BAD_VALUE", fromTablet(tablet, "POST", "/v1/sync/batches", Map.of("records", many)).code());
        Map<String, Object> big = record(UUID.randomUUID(), "registry.owner");
        big.put("payload", Map.of("note", "x".repeat(2_100_000)));
        assertEquals("TOO_LARGE", upload(tablet, big).code());
        many.remove(0);
        assertEquals(500, fromTablet(tablet, "POST", "/v1/sync/batches", Map.of("records", many))
                .body().path("receipts").size());
    }

    @Test
    @Req("DEV-07")
    void aBadPositionIsDroppedAndTheRecordKept() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> record = record(UUID.randomUUID(), "registry.owner");
        record.put("gps", Map.of("lat", 123.0, "lon", 45.0));
        assertEquals("PENDING", status(upload(tablet, record), 0));
        assertEquals("BAD_GPS", super.admin.queryForObject("SELECT flags FROM sync.receipt", String.class));
        assertNull(json.readTree(super.admin.queryForObject("SELECT body FROM sync.content", String.class)).get("gps"));
    }

    @Test
    @Req("DEV-11")
    void aClockAheadIsFlaggedAndBothTimesAreKept() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> record = record(UUID.randomUUID(), "registry.owner");
        record.put("capturedAt", NOW.plusSeconds(11 * 60).toString());
        upload(tablet, record);
        assertEquals("CLOCK_AHEAD", super.admin.queryForObject("SELECT flags FROM sync.receipt", String.class));
        assertEquals(1, count("SELECT count(*) FROM sync.receipt WHERE received_at < captured_at"));
    }

    @Test
    @Req("DEV-09")
    void anOutdatedAppKeepsItsRecords() throws Exception {
        Tablet tablet = activeTablet(officer);
        settings.values.put("sync.min-app-version", "5");
        Map<String, Object> record = record(UUID.randomUUID(), "registry.owner");
        assertEquals("APP_OUTDATED", upload(tablet, record).code());
        Reply newer = fromTablet(tablet, "POST", "/v1/sync/batches", Map.of("records", List.of(record)),
                "X-App-Version", "5");
        assertEquals("PENDING", status(newer, 0));
    }

    @Test
    @Req("FR-UR-88")
    void aBatchNeedsTheTabletSignature() throws Exception {
        Tablet tablet = activeTablet(officer);
        tablet.keys = newKeys();
        assertEquals("BAD_SIGNATURE", upload(tablet, record(UUID.randomUUID(), "registry.owner")).code());
        assertEquals(0, count("SELECT count(*) FROM sync.receipt"));
    }

    private Map<String, Object> encrypt(Object batch) throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] aesKey = new byte[32];
        byte[] iv = new byte[12];
        random.nextBytes(aesKey);
        random.nextBytes(iv);
        PublicKey server = KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(crypto.publicKey())));
        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.ENCRYPT_MODE, server, new OAEPParameterSpec("SHA-256", "MGF1",
                MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("key", Base64.getEncoder().encodeToString(rsa.doFinal(aesKey)));
        envelope.put("iv", Base64.getEncoder().encodeToString(iv));
        envelope.put("data", Base64.getEncoder().encodeToString(aes.doFinal(json.writeValueAsBytes(batch))));
        return envelope;
    }

    @Test
    @Req("US-SYN-01")
    void anEncryptedBatchIsOpenedAndATamperedOneRefused() throws Exception {
        Tablet tablet = activeTablet(officer);
        Map<String, Object> envelope = encrypt(Map.of("records", List.of(record(UUID.randomUUID(), "registry.owner"))));
        assertEquals("PENDING", status(fromTablet(tablet, "POST", "/v1/sync/batches", envelope), 0));
        String data = (String) envelope.get("data");
        envelope.put("data", (data.startsWith("A") ? "B" : "A") + data.substring(1));
        assertEquals("BAD_BATCH", fromTablet(tablet, "POST", "/v1/sync/batches", envelope).code());
    }
}
