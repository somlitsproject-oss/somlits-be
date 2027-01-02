package so.molfr.somlits.audit.svc;

import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.test.ServiceTest;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.test.FakeAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.svc.repository.ChainRepository;
import so.molfr.somlits.audit.svc.service.ChainService;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

@Import(FakeAccess.Config.class)
class AuditTest extends ServiceTest {
    @Autowired AuditClient audit;
    @Autowired ChainService chain;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate app; // connected as somlits_app

    @Autowired FakeAccess users;

    private Staff staff(String role, Scope scope) {
        return users.add(role, scope, clock.instant());
    }


    @Override
    protected String tables() {
        return "audit.audit_entry, audit.audit_entry_id, audit.audit_pending, audit.audit_chain, audit.audit_anchor, "
                + "audit.audit_check, audit.audit_refused";
    }

    @BeforeEach
    void forgetAnchors() throws java.io.IOException {
        java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("target/audit-anchor.log"));
    }

    @Test @Req("FR-UR-105")
    void otherServicesDeliverEntriesWithTheInternalKey() throws Exception {
        var sent = new java.util.LinkedHashMap<String, Object>();
        sent.put("entryId", UUID.randomUUID().toString());
        sent.put("occurredAt", clock.instant().toString());
        sent.put("action", "ROLE_GRANTED");
        sent.put("outcome", "SUCCESS");
        sent.put("actorLabel", "SYSTEM");
        sent.put("channel", "SYSTEM");
        sent.put("recordId", "from-auth");
        sent.put("correlationId", "c-1");
        assertEquals(401, call("POST", "/internal/audit", null, sent).status());
        for (int i = 0; i < 2; i++) {
            assertEquals(204, call("POST", "/internal/audit", null, sent, "X-Internal-Key", "local-only-internal-key-not-for-production").status());
        }
        assertEquals(1, entries("from-auth"));
    }

    @Test @Req("FR-UR-105")
    void valuesTheTableCannotHoldDoNotLoseTheEntry() throws Exception {
        // Sent as another service would send it: the builder's checks do not run on what arrives.
        var sent = new java.util.LinkedHashMap<String, Object>();
        sent.put("entryId", UUID.randomUUID().toString());
        sent.put("occurredAt", clock.instant().toString());
        sent.put("action", "TEST");
        sent.put("outcome", "SUCCESS");
        sent.put("actorLabel", "SYSTEM");
        sent.put("channel", "SYSTEM");
        sent.put("recordType", "THING");
        sent.put("recordId", "bad\u0000values");
        sent.put("reason", "a\u0000b");
        sent.put("latitude", 91);
        sent.put("longitude", 999.9999999);
        sent.put("correlationId", "c-2");
        assertEquals(204, call("POST", "/internal/audit", null, sent,
                "X-Internal-Key", "local-only-internal-key-not-for-production").status());
        assertEquals(1, count("""
                SELECT count(*) FROM audit.audit_entry
                WHERE record_id = 'badvalues' AND reason = 'ab' AND latitude IS NULL AND longitude IS NULL"""));
    }

    @Test @Req("FR-UR-105")
    void onlyNationalRolesReadTheTrail() throws Exception {
        audit.record(event("secret"));
        UUID id = admin.queryForObject("SELECT entry_id FROM audit.audit_entry WHERE record_id = 'secret'", UUID.class);
        for (String role : new String[] {"R22", "R21", "DPO"}) {
            for (Scope local : new Scope[] {Scope.district("0703"), Scope.region("07"),
                    new Scope(ScopeLevel.STATE, "SW")}) {
                String token = staff(role, local).token();
                assertEquals(403, call("GET", "/v1/audit-entries?recordId=secret", token, null).status(), role + local);
                assertEquals(403, call("GET", "/v1/audit-entries/" + id, token, null).status(), role + local);
            }
            String national = staff(role, Scope.NATIONAL).token();
            assertEquals(200, call("GET", "/v1/audit-entries?recordId=secret", national, null).status(), role);
            assertEquals(200, call("GET", "/v1/audit-entries/" + id, national, null).status(), role);
        }
    }

    private static AuditEvent event(String record) {
        return AuditEvent.of("TEST").record("THING", record).change("{\"a\":1}", "{\"a\":2}").build();
    }

    private long entries(String record) {
        return count("SELECT count(*) FROM audit.audit_entry WHERE record_id = ?", record);
    }

    /** reset() writes entries of its own; start these tests from an empty trail. */
    private void clear() {
        admin.execute("""
                SET session_replication_role = replica;
                TRUNCATE audit.audit_entry, audit.audit_entry_id, audit.audit_pending, audit.audit_chain, audit.audit_check;
                SET session_replication_role = origin;""");
    }

    @Test @Req({"FR-UR-105", "NFR-13", "NFR-16"})
    void savedWithTheChangeAndNeverTwice() {
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
            audit.record(event("rolled-back"));
            audit.recordAlways(event("kept"));
            throw new IllegalStateException();
        }));
        assertEquals(0, entries("rolled-back"));
        assertEquals(1, entries("kept"));
        var same = AuditEvent.of("TEST").entryId(UUID.randomUUID()).occurredAt(Instant.parse("2027-01-01T00:00:00Z"))
                .record("THING", "once").build();
        audit.record(same);
        audit.record(same);
        assertEquals(1, entries("once"));
        assertThrows(ApiException.class, () -> audit.record(
                AuditEvent.of("TEST").change(null, "{\"phone\":\"+252610000001\"}").build()));
    }

    @Test @Req("NFR-13")
    void theAppCannotChangeTheTrail() {
        audit.record(event("fixed"));
        chain.seal();
        for (String sql : new String[] {"UPDATE audit.audit_entry SET reason = 'x'", "DELETE FROM audit.audit_entry",
                "TRUNCATE audit.audit_entry", "DELETE FROM audit.audit_chain"}) {
            assertThrows(DataAccessException.class, () -> app.execute(sql), sql);
            if (!sql.startsWith("TRUNCATE")) assertThrows(DataAccessException.class, () -> admin.execute(sql), sql);
        }
    }

    @Test @Req({"NFR-13", "US-AUD-01"})
    void chainIsCompleteAndShowsTampering() throws Exception {
        clear();
        parallel(100, i -> () -> { audit.record(event("p" + i)); return i; });
        parallel(2, i -> () -> chain.seal());
        chain.seal();
        assertEquals(100, count("SELECT count(*) FROM audit.audit_chain"));
        assertEquals(100, count("SELECT max(chain_no) FROM audit.audit_chain"));
        assertEquals(0, count("SELECT count(*) FROM audit.audit_pending"));
        assertTrue(chain.verify().isOk());

        chain.anchor();
        UUID last = admin.queryForObject("SELECT entry_id FROM audit.audit_chain WHERE chain_no = 100", UUID.class);
        tamper("DELETE FROM audit.audit_chain WHERE chain_no = 100",
                "DELETE FROM audit.audit_entry WHERE entry_id = '" + last + "'");
        assertEquals(100L, chain.verify().getBrokenAt()); // only the anchor can see a missing end

        tamper("UPDATE audit.audit_entry SET old_value = 'edited' WHERE entry_id = "
                + "(SELECT entry_id FROM audit.audit_chain WHERE chain_no = 40)");
        var result = chain.verify();
        assertFalse(result.isOk());
        assertEquals(40L, result.getBrokenAt());
    }

    private void tamper(String... sql) {
        admin.execute("SET session_replication_role = replica; " + String.join("; ", sql)
                + "; SET session_replication_role = origin;");
    }

    @Test @Req("NFR-16")
    void datesBeyondThePartitionsStillSave() {
        audit.record(AuditEvent.of("TEST").occurredAt(Instant.parse("2030-05-01T00:00:00Z")).record("THING", "far").build());
        assertEquals(1, count("SELECT count(*) FROM audit.audit_entry_default"));
        assertTrue(warningContains("default partition"));
        tamper("DELETE FROM audit.audit_entry_default", "DELETE FROM audit.audit_pending");
    }

    @Test @Req({"FR-UR-105", "FR-DP-10", "NFR-08"})
    void auditorsSearchAndTheSearchIsRecorded() throws Exception {
        var auditor = staff("R22", Scope.NATIONAL);
        clock.fix(null);
        String day = LocalDate.now(ZoneOffset.UTC).toString();
        audit.record(AuditEvent.of("VIEW").record("OWNER", "SO-07-0000001-1").device("TABLET", "TAB-0731")
                .gps(2.04, 45.34).district("0703").build());
        // Test clocks run ahead, so search by record (any dates).
        var found = call("GET", "/v1/audit-entries?recordId=SO-07-0000001-1", auditor.token(), null);
        assertEquals(200, found.status(), found.body().toString());
        var item = found.body().path("items").get(0);
        assertEquals("TAB-0731", item.path("deviceId").asText());
        assertEquals("0703", item.path("districtCode").asText());
        assertEquals(1, count("SELECT count(*) FROM audit.audit_entry WHERE action = 'VIEW' AND record_type = 'AUDIT_TRAIL'"));
        assertEquals(200, call("GET", "/v1/audit-entries/" + item.path("entryId").asText(), auditor.token(), null).status());

        assertEquals("BAD_RANGE", call("GET", "/v1/audit-entries", auditor.token(), null).code());
        assertEquals("BAD_RANGE",
                call("GET", "/v1/audit-entries?from=2027-01-01&to=2027-02-10", auditor.token(), null).code());
        var page = call("GET", "/v1/audit-entries?from=" + day + "&to=" + LocalDate.now(ZoneOffset.UTC).plusDays(30)
                + "&limit=2", auditor.token(), null).body();
        assertEquals(2, page.path("items").size());
        assertTrue(page.path("nextCursor").isTextual());

        assertEquals(403, call("GET", "/v1/audit-entries?recordId=x", staff(null, null).token(), null).status());
        assertEquals(1, count("SELECT count(*) FROM audit.audit_entry WHERE action = 'ACCESS_DENIED' AND outcome = 'DENIED'"));
    }

    private static final String FORGE = "INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, action, outcome, "
            + "actor_label, channel, correlation_id) VALUES (gen_random_uuid(), 999999, now() - interval '30 days', "
            + "'APPROVAL', 'SUCCESS', 'forged', 'WEB', 'x')";

    private void sealedTrail() {
        clear();
        audit.record(event("one"));
        chain.seal();
        assertTrue(chain.verify().isOk());
    }

    @Test @Req({"NFR-13", "US-AUD-01"})
    void anEntryPutInDirectlyIsFound() {
        sealedTrail();
        audit.record(event("still-waiting"));
        assertTrue(chain.verify().isOk()); // waiting to be sealed is normal
        app.execute(FORGE);
        var result = chain.verify();
        assertFalse(result.isOk());
        assertTrue(result.getProblem().contains("outside the chain"), result.getProblem());
    }

    @Test @Req({"NFR-13", "US-AUD-01"})
    void anEntryTakenOutOfTheSealingQueueIsFound() {
        sealedTrail();
        audit.record(event("dropped"));
        app.execute("DELETE FROM audit.audit_pending");
        assertFalse(chain.verify().isOk());
    }

    @Test @Req("NFR-13")
    void aMissingAnchorFileIsReported() throws Exception {
        sealedTrail();
        chain.anchor();
        assertTrue(chain.verify().isOk());
        java.nio.file.Files.delete(java.nio.file.Path.of("target/audit-anchor.log"));
        var result = chain.verify();
        assertFalse(result.isOk());
        assertTrue(result.getProblem().contains("anchor file"), result.getProblem());
    }

    @Test @Req("NFR-13")
    void aFailedCheckIsKeptAndShownAsAWarning() {
        sealedTrail();
        app.execute(FORGE);
        chain.verify();
        assertEquals(1, count("SELECT count(*) FROM audit.audit_check WHERE NOT ok"));
        assertTrue(warningContains("last chain check failed"),
                chain.warnings().toString());
    }

    @Test @Req("FR-UR-105")
    void aRefusedEntryIsReportedUntilItArrives() throws Exception {
        var sent = new java.util.LinkedHashMap<String, Object>(Map.of("entryId", UUID.randomUUID().toString(),
                "occurredAt", clock.instant().toString(), "action", "TEST", "outcome", "SUCCESS",
                "actorLabel", "SYSTEM", "channel", "SYSTEM", "correlationId", "c-3",
                "newValue", "{\"phone\":\"+252610000001\"}"));
        String key = "local-only-internal-key-not-for-production";
        for (int i = 0; i < 2; i++) {
            assertEquals(422, call("POST", "/internal/audit", null, sent, "X-Internal-Key", key).status());
        }
        assertTrue(warningStartsWith("1 entries were refused"),
                chain.warnings().toString());
        sent.remove("newValue");
        assertEquals(204, call("POST", "/internal/audit", null, sent, "X-Internal-Key", key).status());
        assertFalse(warningContains("refused"));
    }

    private Map<String, Object> delivered(UUID id, String newValue) {
        var e = new java.util.LinkedHashMap<String, Object>(Map.of("entryId", id.toString(),
                "occurredAt", clock.instant().toString(), "action", "BATCH", "outcome", "SUCCESS",
                "actorLabel", "SYSTEM", "channel", "SYSTEM", "correlationId", "c-4"));
        if (newValue != null) e.put("newValue", newValue);
        return e;
    }

    @Test @Req({"FR-UR-105", "NFR-16"})
    void aBatchIsTakenAndOnlyTheBadEntryIsRefused() throws Exception {
        UUID bad = UUID.randomUUID();
        var batch = java.util.List.of(delivered(UUID.randomUUID(), null),
                delivered(bad, "{\"phone\":\"+252610000001\"}"), delivered(UUID.randomUUID(), null));
        var reply = call("POST", "/internal/audit/batch", null, batch,
                "X-Internal-Key", "local-only-internal-key-not-for-production");
        assertEquals(200, reply.status());
        assertEquals(1, reply.body().path("refused").size());
        assertEquals(bad.toString(), reply.body().path("refused").get(0).asText());
        assertEquals(2, count("SELECT count(*) FROM audit.audit_entry WHERE action = 'BATCH'"));
        assertTrue(warningStartsWith("1 entries were refused"));
        assertEquals(401, call("POST", "/internal/audit/batch", null, batch).status());
    }

    @Test @Req("NFR-16")
    void sealingCatchesUpWithABacklogInOneRun() {
        clear();
        admin.execute("""
                WITH e AS (INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, action, outcome, actor_label,
                    channel, correlation_id)
                  SELECT gen_random_uuid(), nextval('audit.event_no'), now(), 'LOAD', 'SUCCESS', 'load', 'SYSTEM', 'x'
                  FROM generate_series(1, 12000) RETURNING event_no, entry_id, occurred_at)
                INSERT INTO audit.audit_pending SELECT event_no, entry_id, occurred_at FROM e""");
        assertEquals(12000, chain.seal());
        assertTrue(chain.verify().isOk());
    }

    @Test @Req("NFR-16")
    void monthlyStorageIsCreatedAheadByTheService() {
        app.queryForObject("SELECT audit.ensure_partitions(DATE '2029-06-01')", Integer.class);
        assertEquals(0, app.queryForObject("SELECT audit.ensure_partitions(DATE '2029-06-01')", Integer.class));
        audit.record(AuditEvent.of("TEST").occurredAt(Instant.parse("2029-05-15T00:00:00Z")).record("THING", "y").build());
        assertEquals(0, count("SELECT count(*) FROM audit.audit_entry_default"));
        // a month that already has rows in the spare partition is left out, without failing the job
        audit.record(AuditEvent.of("TEST").occurredAt(Instant.parse("2029-08-10T00:00:00Z")).record("THING", "z").build());
        app.queryForObject("SELECT audit.ensure_partitions(DATE '2029-09-01')", Integer.class);
        assertEquals(1, count("SELECT count(*) FROM audit.audit_entry_default"));
        assertThrows(DataAccessException.class,
                () -> app.queryForObject("SELECT audit.ensure_partitions(DATE '2999-01-01')", Integer.class));
        tamper("DELETE FROM audit.audit_entry_default", "DELETE FROM audit.audit_pending");
    }

    private void addAndSeal(String record) {
        audit.record(event(record));
        chain.seal();
    }

    private void edit(int chainNo) {
        tamper("UPDATE audit.audit_entry SET old_value = 'edited' WHERE entry_id = "
                + "(SELECT entry_id FROM audit.audit_chain WHERE chain_no = " + chainNo + ")");
    }

    @Test @Req({"NFR-13", "NFR-16"})
    void theNightlyCheckLooksAtNewRowsAndTheWeeklyOneAtAll() {
        sealedTrail();
        addAndSeal("two");
        edit(1);
        var nightly = chain.verifyRecent();
        assertTrue(nightly.isOk(), nightly.getProblem());
        assertEquals(2, nightly.getCheckedThrough());
        assertFalse(chain.verify().isOk());
        assertFalse(chain.verifyRecent().isOk()); // once something failed, every check is a full one again

        sealedTrail();
        addAndSeal("two");
        edit(2);
        assertFalse(chain.verifyRecent().isOk());
    }

    @Test @Req("NFR-16")
    void theSealerDoesNotReadAWholeMonthToFindWhatIsWaiting() {
        clear();
        admin.execute("""
                WITH e AS (INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, action, outcome, actor_label,
                    channel, correlation_id)
                  SELECT gen_random_uuid(), nextval('audit.event_no'), timestamptz '2026-12-15', 'LOAD', 'SUCCESS',
                    'load', 'SYSTEM', 'x' FROM generate_series(1, 20000) RETURNING event_no, entry_id, occurred_at)
                INSERT INTO audit.audit_pending SELECT event_no, entry_id, occurred_at FROM e ORDER BY event_no LIMIT 5000""");
        admin.execute("ANALYZE audit.audit_entry; ANALYZE audit.audit_pending");
        List<String> plan = admin.queryForList("EXPLAIN (ANALYZE) " + ChainRepository.WAITING, String.class);
        for (String line : plan) {
            assertFalse(readsWholePartition(line), String.join("\n", plan));
        }
    }

    @Test @Req({"NFR-13", "US-AUD-01"})
    void badRowsInTheSealingQueueDoNotStopSealing() {
        sealedTrail();
        // a sealed entry queued again, and a row for an entry that does not exist
        app.execute("INSERT INTO audit.audit_pending SELECT 0, entry_id, occurred_at FROM audit.audit_chain");
        app.execute("INSERT INTO audit.audit_pending VALUES (-1, gen_random_uuid(), now())");
        audit.record(event("later"));
        // and the new one queued twice
        app.execute("INSERT INTO audit.audit_pending SELECT -2, entry_id, occurred_at FROM audit.audit_pending "
                + "WHERE event_no > 0");
        assertEquals(1, chain.seal());
        assertEquals(0, count("SELECT count(*) FROM audit.audit_pending"));
        assertTrue(chain.verify().isOk());
    }

    @Test @Req("NFR-13")
    void aRemovedOrShortenedAnchorFileStaysReported() throws Exception {
        var file = java.nio.file.Path.of("target/audit-anchor.log");
        sealedTrail();
        chain.anchor();
        java.nio.file.Files.delete(file);
        addAndSeal("two");
        chain.anchor(); // the next hourly run writes a new file
        var result = chain.verify();
        assertFalse(result.isOk());
        assertTrue(result.getProblem().contains("anchor file"), result.getProblem());

        clear();
        tamper("DELETE FROM audit.audit_anchor");
        java.nio.file.Files.delete(file);
        addAndSeal("one");
        chain.anchor();
        addAndSeal("two");
        chain.anchor();
        assertTrue(chain.verify().isOk());
        var lines = java.nio.file.Files.readAllLines(file);
        java.nio.file.Files.write(file, lines.subList(1, 2));
        assertFalse(chain.verify().isOk());
    }

    @Test @Req("FR-UR-105")
    void aRefusedRequestOnAVeryLongAddressIsStillRecorded() throws Exception {
        String path = "/v1/audit-entries/" + (UUID.randomUUID() + "-").repeat(10)
                + randomIds(150);
        var stranger = so.molfr.somlits.test.DevStaff.token("nobody", clock.instant(), true);
        assertEquals(403, call("GET", path, stranger, null).status());
        assertEquals(1, count("SELECT count(*) FROM audit.audit_entry WHERE action = 'ACCESS_DENIED'"));
    }

    @Autowired org.springframework.scheduling.TaskScheduler scheduler;

    @Test @Req("NFR-16")
    void aLongJobDoesNotHoldUpTheOtherJobs() throws Exception {
        var release = new java.util.concurrent.CountDownLatch(1);
        var otherRan = new java.util.concurrent.CountDownLatch(1);
        try {
            scheduler.schedule(() -> {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, java.time.Instant.now());
            scheduler.schedule(otherRan::countDown, java.time.Instant.now().plusMillis(100));
            assertTrue(otherRan.await(5, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            release.countDown();
        }
    }

    private static final String KEY = "local-only-internal-key-not-for-production";

    @Test @Req({"NFR-13", "US-AUD-01"})
    void aMadeUpCheckResultDoesNotHideAFailure() {
        sealedTrail(); // leaves a real "ok" result behind
        app.execute(FORGE);
        chain.verify();
        app.execute("INSERT INTO audit.audit_check (checked_at, ok, checked_through) "
                + "VALUES (now() + interval '100 days', true, 999999)");
        assertFalse(chain.lastCheck().isOk());
        // the old real "ok" result, written again
        app.execute("INSERT INTO audit.audit_check (checked_at, ok, checked_through, broken_at, problem, mac) "
                + "SELECT checked_at, ok, checked_through, broken_at, problem, mac FROM audit.audit_check "
                + "WHERE ok AND mac IS NOT NULL");
        assertFalse(chain.lastCheck().isOk());
        assertTrue(warningContains("last chain check failed"));
    }

    @Test @Req("FR-UR-105")
    void anEntryTheDatabaseCannotStoreIsRefusedAndReported() throws Exception {
        String longId = randomIds(100);
        var tooLong = delivered(UUID.randomUUID(), null);
        tooLong.put("recordType", "THING");
        tooLong.put("recordId", longId);
        var badDate = delivered(UUID.randomUUID(), null);
        badDate.put("occurredAt", "+999999999-01-01T00:00:00Z");
        for (var bad : java.util.List.of(tooLong, badDate)) {
            assertEquals(422, call("POST", "/internal/audit", null, bad, "X-Internal-Key", KEY).status());
        }
        assertTrue(warningStartsWith("2 entries were refused"),
                chain.warnings().toString());
        var batch = call("POST", "/internal/audit/batch", null,
                java.util.List.of(tooLong, delivered(UUID.randomUUID(), null)), "X-Internal-Key", KEY);
        assertEquals(200, batch.status());
        assertEquals(1, batch.body().path("refused").size());
        var nul = delivered(UUID.randomUUID(), null);
        nul.put("action", "NUL\u0000HERE");
        nul.put("deviceId", "d\u00001");
        assertEquals(204, call("POST", "/internal/audit", null, nul, "X-Internal-Key", KEY).status());
    }

    @Test @Req("FR-DP-10")
    void personalDataUnderOtherNamesIsRefused() throws Exception {
        for (String value : new String[] {"{\"phoneNumber\":\"x\"}", "{\"mobile_no\":\"x\"}", "{\"email\":\"x\"}",
                "{\"dateOfBirth\":\"x\"}", "{\"first_name\":\"x\"}", "{\"contact\":\"a.b@example.so\"}"}) {
            var sent = delivered(UUID.randomUUID(), value);
            assertEquals(422, call("POST", "/internal/audit", null, sent, "X-Internal-Key", KEY).status(), value);
        }
        for (String field : new String[] {"deviceId", "actorRole"}) {
            var sent = delivered(UUID.randomUUID(), null);
            sent.put(field, "+252610000001");
            assertEquals(422, call("POST", "/internal/audit", null, sent, "X-Internal-Key", KEY).status(), field);
        }
        var auditor = staff("R22", Scope.NATIONAL).token();
        var searched = call("GET", "/v1/audit-entries?recordId=0610000001", auditor, null);
        assertEquals("PERSONAL_DATA", searched.code());
        assertEquals(0, count("SELECT count(*) FROM audit.audit_entry WHERE record_id = '0610000001'"));
        // a phone number sent as the device name is left out, and the request still works
        assertEquals(200, call("GET", "/v1/audit-entries?recordId=device", auditor, null,
                "X-Device-Id", "0610000001").status());
        assertEquals(0, count("SELECT count(*) FROM audit.audit_entry WHERE device_id = '0610000001'"));
    }

    @Test @Req({"FR-UR-105", "FR-DP-10"})
    void theRecordedSearchSaysWhatWasLookedFor() throws Exception {
        var auditor = staff("R22", Scope.NATIONAL).token();
        UUID person = UUID.randomUUID();
        String day = LocalDate.now(ZoneOffset.UTC).toString();
        assertEquals(200, call("GET", "/v1/audit-entries?from=" + day + "&to=" + day + "&actorId=" + person
                + "&action=SIGN_IN&district=0703", auditor, null).status());
        String filters = admin.queryForObject("SELECT new_value FROM audit.audit_entry WHERE record_type = 'AUDIT_TRAIL' "
                + "ORDER BY event_no DESC LIMIT 1", String.class);
        for (String part : new String[] {person.toString(), "SIGN_IN", "0703", day}) {
            assertTrue(filters != null && filters.contains(part), part + " in " + filters);
        }
    }

    private void load(int rows, int waiting) {
        clear();
        admin.execute("""
                WITH e AS (INSERT INTO audit.audit_entry (entry_id, event_no, occurred_at, recorded_at, action, outcome,
                    actor_label, channel, correlation_id, record_type, record_id)
                  SELECT gen_random_uuid(), nextval('audit.event_no'), timestamptz '2026-12-15',
                    timestamptz '2026-12-15', 'LOAD', 'SUCCESS', 'load', 'SYSTEM', 'x', 'THING', 'r' || g
                  FROM generate_series(1, %d) g RETURNING event_no, entry_id, occurred_at)
                INSERT INTO audit.audit_pending SELECT event_no, entry_id, occurred_at FROM e ORDER BY event_no LIMIT %d"""
                .formatted(rows, waiting));
        admin.execute("ANALYZE audit.audit_entry; ANALYZE audit.audit_pending");
    }

    private String plan(String sql) {
        return String.join("\n", admin.queryForList("EXPLAIN (ANALYZE) " + sql, String.class));
    }

    @Test @Req("NFR-16")
    void searchByActionOrRecordAloneUsesAnIndex() {
        load(20000, 0);
        String month = " AND occurred_at >= '2026-12-01' AND occurred_at < '2027-01-01' "
                + "ORDER BY occurred_at DESC, event_no DESC LIMIT 51";
        String action = plan("SELECT * FROM audit.audit_entry WHERE action = 'RARE'" + month);
        assertTrue(action.contains("2026_12_action_occurred_at_idx"), action);
        String record = plan("SELECT * FROM audit.audit_entry WHERE record_id = 'r7'" + month);
        assertTrue(record.contains("2026_12_record_id_occurred_at_idx"), record);
    }

    @Test @Req("NFR-16")
    void theWaitingWarningDoesNotReadAWholeMonth() {
        load(20000, 5000);
        String plan = plan(ChainRepository.LATE);
        for (String line : plan.split("\n")) {
            assertFalse(readsWholePartition(line), plan);
        }
        assertTrue(warningContains("waited over 1 minute"));
    }

    @Test @Req("NFR-13")
    void theChainStatusIsShownToOfficersOnly() throws Exception {
        sealedTrail();
        app.execute(FORGE);
        chain.verify();
        for (String role : new String[] {"R22", "R21"}) {
            var reply = call("GET", "/v1/audit-chain/status", staff(role, Scope.NATIONAL).token(), null);
            assertEquals(200, reply.status(), role);
            assertEquals(1, reply.body().path("lastSealed").asLong());
            assertFalse(reply.body().path("lastCheck").path("ok").asBoolean(true));
            assertTrue(reply.body().path("warnings").toString().contains("last chain check failed"));
        }
        assertEquals(401, call("GET", "/v1/audit-chain/status", null, null).status());
        assertEquals(403, call("GET", "/v1/audit-chain/status", staff("DPO", Scope.NATIONAL).token(), null).status());
        assertEquals(403, call("GET", "/v1/audit-chain/status", staff(null, null).token(), null).status());
    }

    private boolean warningContains(String part) {
        for (String warning : chain.warnings()) {
            if (warning.contains(part)) return true;
        }
        return false;
    }

    private boolean warningStartsWith(String start) {
        for (String warning : chain.warnings()) {
            if (warning.startsWith(start)) return true;
        }
        return false;
    }

    private static boolean readsWholePartition(String planLine) {
        return planLine.contains("Seq Scan on audit_entry_2026_12") && !planLine.contains("never executed");
    }

    private static String randomIds(int count) {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < count; i++) ids.append(UUID.randomUUID());
        return ids.toString();
    }
}
