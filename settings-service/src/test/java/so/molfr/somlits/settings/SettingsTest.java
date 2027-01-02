package so.molfr.somlits.settings;

import com.fasterxml.jackson.databind.JsonNode;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import so.molfr.somlits.test.ServiceTest;
import so.molfr.somlits.security.Scope;
import org.junit.jupiter.api.BeforeEach;
import so.molfr.somlits.settings.model.OrgUnit;
import so.molfr.somlits.settings.service.OrgService;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.test.FakeAccess;
import org.springframework.beans.factory.annotation.Autowired;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.settings.model.CodeItem;
import so.molfr.somlits.settings.service.CodeListService;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

@Import(FakeAccess.Config.class)
class SettingsTest extends ServiceTest {
    private static final String SELF = "registration.self-service.enabled";

    @Autowired SettingsClient settings;
    @Autowired CodeListService codeLists;
    @Autowired OrgService org;
    @Autowired FakeAccess users;

    private Staff staff(String role, Scope scope) {
        return users.add(role, scope, clock.instant());
    }

    private Staff admin() {
        return staff("R21", Scope.NATIONAL);
    }

    private static so.molfr.somlits.security.Scope region(String code) {
        return Scope.region(code);
    }

    @Override
    protected String tables() {
        return "platform.setting_value, platform.office_coverage, platform.office, platform.org_unit";
    }

    @BeforeEach
    void government() {
        admin.update("DELETE FROM platform.code_item WHERE list_name <> 'species' OR code = 'DONKEY'");
        org.addUnits(List.of(
                new OrgUnit("S1", "STATE", "Test State", null, true),
                new OrgUnit("07", "REGION", "Region 07", "S1", true),
                new OrgUnit("22", "REGION", "Region 22", "S1", true),
                new OrgUnit("0703", "DISTRICT", "District 0703", "07", true),
                new OrgUnit("2201", "DISTRICT", "District 2201", "22", true),
                new OrgUnit("2202", "DISTRICT", "District 2202", "22", true)));
    }

    @Test @Req("NFR-31")
    void otherServicesNeedTheInternalKey() throws Exception {
        String url = "/internal/settings/auth.pin.max-attempts";
        assertEquals(401, mvc.perform(get(url))
                .andReturn().getResponse().getStatus());
        assertEquals("5", call("GET", url, null, null, "X-Internal-Key", "local-only-internal-key-not-for-production").body().path("value").asText());
    }

    private Reply put(String token, String key, int version, String level, String code, String value) throws Exception {
        return call("PUT", "/v1/settings/" + key, token,
                Map.of("scopeLevel", level, "scopeCode", code, "value", value, "reason", "test"),
                "If-Match", String.valueOf(version));
    }

    private boolean self(String district) {
        return settings.get(Key.SELF_REGISTRATION, district);
    }

    @Test @Req({"NFR-31", "FR-UR-06", "FR-UR-07"})
    void districtThenRegionThenStateThenNationalThenDefault() throws Exception {
        String t = admin().token();
        assertTrue(self("2201"));
        assertEquals(200, put(t, SELF, 0, "NATIONAL", "ALL", "false").status());
        assertFalse(self("2201"));
        put(t, SELF, 0, "REGION", "22", "true");
        assertTrue(self("2201"));
        put(t, SELF, 0, "DISTRICT", "2201", "false");
        assertFalse(self("2201"));
        assertTrue(self("2202"));
        assertFalse(self("0703"));
    }

    @Test @Req({"NFR-31", "FR-UR-09"})
    void limitsScopeReasonVersionAndRole() throws Exception {
        String t = admin().token();
        String pin = "auth.pin.max-attempts";
        assertEquals("BAD_VALUE", put(t, pin, 0, "NATIONAL", "ALL", "0").code());
        assertEquals("BAD_VALUE", put(t, pin, 0, "NATIONAL", "ALL", "abc").code());
        assertEquals("SCOPE_NOT_ALLOWED", put(t, "auth.otp.length", 0, "DISTRICT", "2201", "7").code());
        assertEquals("SCOPE_NOT_ALLOWED", put(t, SELF, 0, "DISTRICT", "9999", "false").code());
        assertEquals("UNKNOWN_KEY", put(t, "no.such.key", 0, "NATIONAL", "ALL", "1").code());
        assertEquals("REASON_REQUIRED", call("PUT", "/v1/settings/" + pin, t,
                Map.of("scopeLevel", "NATIONAL", "value", "4"), "If-Match", "0").code());
        assertEquals(403, put(staff(null, null).token(), pin, 0, "NATIONAL", "ALL", "4").status());
        assertEquals(403, put(staff("R21", region("07")).token(), pin, 0, "NATIONAL", "ALL", "4").status());
        assertEquals(0, count("SELECT count(*) FROM platform.setting_value"));

        assertEquals(5, settings.get(Key.PIN_MAX_ATTEMPTS));
        assertEquals(200, put(t, pin, 0, "NATIONAL", "ALL", "4").status());
        assertEquals(4, settings.get(Key.PIN_MAX_ATTEMPTS));
        assertEquals("VERSION_CONFLICT", put(t, pin, 0, "NATIONAL", "ALL", "3").code());
        var both = parallel(2, i -> () -> put(t, pin, 1, "NATIONAL", "ALL", "5").status());
        List<Integer> statuses = new ArrayList<>(both);
        Collections.sort(statuses);
        assertEquals(List.of(200, 409), statuses);
        var history = call("GET", "/v1/settings/" + pin + "/history", t, null).body();
        assertEquals(2, history.size());
        assertEquals("test", history.get(0).path("reason").asText());
    }

    @Test @Req({"FR-UR-01", "FR-UR-02", "FR-UR-03", "FR-UR-04"})
    void officesAndCoverage() throws Exception {
        String t = admin().token();
        var office = Map.of("name", "Region 22 office", "level", "REGION", "orgUnitCode", "22");
        String first = call("POST", "/v1/offices", t, office).body().path("officeId").asText();
        String second = call("POST", "/v1/offices", t, office).body().path("officeId").asText();
        assertTrue(org.officeFor("2202").isEmpty());
        assertTrue(call("GET", "/v1/setup/coverage", t, null).body().toString().contains("2202"));
        for (String id : List.of(first, second)) {
            assertEquals(200, call("PUT", "/v1/org-units/2202/office", t,
                    Map.of("officeId", id, "reason", "test")).status());
        }
        assertEquals(second, org.officeFor("2202").orElseThrow().toString());
        assertEquals(2, count("SELECT count(*) FROM platform.office_coverage"));
        for (var bad : List.of(Map.of("code", "9901", "level", "DISTRICT", "name", "x", "parentCode", "99"),
                Map.of("code", "0799", "level", "DISTRICT", "name", "x", "parentCode", "22"))) {
            assertEquals("BAD_VALUE", call("POST", "/v1/org-units", t, List.of(bad)).code());
        }
    }

    @Test @Req("BR-DST-04")
    void codeListsKeepRowsAndSendOnlyChanges() throws Exception {
        String t = admin().token();
        var species = codeLists.activeItems("species");
        long revision = 0;
        for (CodeItem item : species) revision = Math.max(revision, item.getRevision());
        var donkey = Map.of("labelSo", "Dameer", "labelEn", "Donkey", "active", false, "reason", "test");
        assertEquals(200, call("PUT", "/v1/code-lists/species/items/DONKEY", t, donkey).status());
        assertFalse(codeLists.isActive("species", "DONKEY"));
        var changes = call("GET", "/v1/code-lists/species?since=" + revision, t, null).body();
        assertEquals(1, changes.size());
        assertEquals("BAD_VALUE", call("PUT", "/v1/code-lists/species/items/X", t,
                Map.of("labelEn", "only english", "reason", "test")).code());
    }

    @Test @Req({"FR-UR-55", "FR-UR-09"})
    void refusesAttemptLimitsThatAuthWouldIgnore() throws Exception {
        String t = admin().token();
        for (String key : List.of("auth.pin.max-attempts", "auth.otp.max-attempts")) {
            assertEquals("BAD_VALUE", put(t, key, 0, "NATIONAL", "ALL", "6").code(), key);
            assertEquals(200, put(t, key, 0, "NATIONAL", "ALL", "5").status(), key);
        }
    }

    @Test @Req("FR-UR-01")
    void aCodeAlreadyUsedByAnotherUnitIsRefused() throws Exception {
        String t = admin().token();
        var state = Map.of("code", "33", "level", "STATE", "name", "Kept");
        assertEquals(201, call("POST", "/v1/org-units", t, List.of(state)).status());
        var region = Map.of("code", "33", "level", "REGION", "name", "Bay", "parentCode", "S1");
        assertEquals("BAD_VALUE", call("POST", "/v1/org-units", t, List.of(region)).code());
        assertEquals(1, count("SELECT count(*) FROM platform.org_unit WHERE code = '33' AND level = 'STATE' AND name = 'Kept'"));
        var renamed = Map.of("code", "33", "level", "STATE", "name", "Renamed");
        assertEquals(201, call("POST", "/v1/org-units", t, List.of(renamed)).status());
    }

    @Test @Req({"FR-UR-06", "FR-UR-76"})
    void onlyTheNationalAdministratorChangesSwitches() throws Exception {
        String regional = staff("R21", region("07")).token();
        for (String key : List.of(SELF, "approval.A1.required")) {
            assertEquals(403, put(regional, key, 0, "REGION", "07", "false").status(), key);
            assertEquals(403, put(regional, key, 0, "DISTRICT", "0703", "false").status(), key);
            assertEquals(200, put(admin().token(), key, 0, "DISTRICT", "0703", "false").status(), key);
        }
    }

    @Test @Req("NFR-31")
    void aRefusalIsAuditedEvenWithAPhoneNumberInTheAddress() throws Exception {
        String outbox = "SELECT count(*) FROM outbox.audit_outbox";
        long before = count(outbox);
        var body = Map.of("labelSo", "a", "labelEn", "b", "reason", "test");
        var reply = call("PUT", "/v1/code-lists/+252612345678/items/x", staff(null, null).token(), body);
        assertEquals(403, reply.status());
        assertEquals(before + 1, count(outbox));
        assertEquals(0, count(outbox + " WHERE payload::text LIKE '%612345678%'"));
    }

    private static final String KEY_HEADER = "local-only-internal-key-not-for-production";

    private String office(String token, String level, String unit) throws Exception {
        var body = new java.util.HashMap<String, String>();
        body.put("name", level + " office");
        body.put("level", level);
        body.put("orgUnitCode", unit);
        return call("POST", "/v1/offices", token, body).body().path("officeId").asText();
    }

    private Reply link(String token, String district, String officeId) throws Exception {
        return call("PUT", "/v1/org-units/" + district + "/office", token, Map.of("officeId", officeId, "reason", "test"));
    }

    private Reply active(String token, String url, boolean active) throws Exception {
        return call("PUT", url + "/active", token, Map.of("active", active, "reason", "test"));
    }

    private Reply remove(String token, String key, int version, String level, String code) throws Exception {
        return call("POST", "/v1/settings/" + key + "/remove", token,
                Map.of("scopeLevel", level, "scopeCode", code, "reason", "test"), "If-Match", String.valueOf(version));
    }

    private long audited(String first, String second) {
        return count("SELECT count(*) FROM outbox.audit_outbox WHERE payload::text LIKE '%" + first
                + "%' AND payload::text LIKE '%" + second + "%'");
    }

    @Test @Req("NFR-31")
    void badInputIsRefusedNotAServerError() throws Exception {
        String t = admin().token();
        var ministry = Map.of("name", "M", "level", "MINISTRY", "orgUnitCode", "zz");
        assertEquals("BAD_VALUE", call("POST", "/v1/offices", t, ministry).code());
        assertEquals("BAD_VALUE", call("POST", "/v1/org-units", t, java.util.Arrays.asList((Object) null)).code());
        assertEquals(422, call("GET", "/internal/settings/" + SELF + "?district=x", null, null, "X-Internal-Key", KEY_HEADER).status());
    }

    @Test @Req("FR-UR-93")
    void anAreaAdministratorSeesOnlyHistoryThatConcernsTheirArea() throws Exception {
        String t = admin().token();
        String key = "approval.A1.required";
        put(t, key, 0, "NATIONAL", "ALL", "true");
        put(t, key, 0, "REGION", "07", "true");
        put(t, key, 0, "DISTRICT", "0703", "true");
        put(t, key, 0, "REGION", "22", "true");
        put(t, key, 0, "DISTRICT", "2201", "true");
        String url = "/v1/settings/" + key + "/history";
        var seen = new java.util.TreeSet<String>();
        JsonNode rows = call("GET", url, staff("R21", region("07")).token(), null).body();
        for (JsonNode row : rows) seen.add(row.path("scopeCode").asText());
        assertEquals(java.util.Set.of("ALL", "07", "0703"), seen);
        assertEquals(5, call("GET", url, t, null).body().size());
    }

    @Test @Req("BR-DST-04")
    void aMistypedListIsRefusedAndAuditKeepsOldAndNewText() throws Exception {
        String t = admin().token();
        var old = Map.of("labelSo", "OldLabelSo", "labelEn", "Goat", "reason", "test");
        var renamed = Map.of("labelSo", "NewLabelSo", "labelEn", "Goat", "reason", "test");
        assertEquals(404, call("PUT", "/v1/code-lists/specis/items/GOAT", t, old).status());
        call("PUT", "/v1/code-lists/species/items/DONKEY", t, old);
        call("PUT", "/v1/code-lists/species/items/DONKEY", t, renamed);
        assertEquals(1, audited("OldLabelSo", "NewLabelSo"));
        var unit = Map.of("code", "S1", "level", "STATE", "name", "Renamed State");
        call("POST", "/v1/org-units", t, List.of(unit));
        assertEquals(1, audited("Test State", "Renamed State"));
    }

    @Test @Req("FR-UR-03")
    void aDistrictIsCoveredByADistrictOfficeOrItsOwnRegionalOffice() throws Exception {
        String t = admin().token();
        assertEquals("BAD_VALUE", link(t, "2202", office(t, "REGION", "07")).code());
        assertEquals("BAD_VALUE", link(t, "2202", office(t, "MINISTRY", null)).code());
        assertEquals("BAD_VALUE", link(t, "2202", office(t, "STATE", "S1")).code());
        assertEquals(200, link(t, "2202", office(t, "REGION", "22")).status());
        assertEquals(200, link(t, "2202", office(t, "DISTRICT", "0703")).status());
    }

    @Test @Req({"FR-UR-09", "NFR-31"})
    void anOverrideCanBeRemoved() throws Exception {
        String t = admin().token();
        put(t, SELF, 0, "NATIONAL", "ALL", "false");
        put(t, SELF, 0, "DISTRICT", "2201", "true");
        assertTrue(self("2201"));
        assertEquals(403, remove(staff("R21", region("22")).token(), SELF, 1, "DISTRICT", "2201").status());
        assertEquals(409, remove(t, SELF, 9, "DISTRICT", "2201").status());
        assertEquals(200, remove(t, SELF, 1, "DISTRICT", "2201").status());
        assertFalse(self("2201"));
        assertEquals(404, remove(t, SELF, 0, "DISTRICT", "2201").status());
        // the version keeps counting, so a screen opened before the removal cannot overwrite the new value
        assertEquals(2, put(t, SELF, 0, "DISTRICT", "2201", "true").body().path("version").asInt());
    }

    @Test @Req({"FR-UR-01", "FR-UR-02"})
    void officesAndUnitsCanBeDeactivatedAndBroughtBack() throws Exception {
        String t = admin().token();
        String first = office(t, "REGION", "07");
        String second = office(t, "REGION", "07");
        link(t, "0703", first);
        assertEquals("OFFICE_IN_USE", active(t, "/v1/offices/" + first, false).code());
        link(t, "0703", second);
        assertEquals(200, active(t, "/v1/offices/" + first, false).status());
        assertEquals("BAD_VALUE", link(t, "0703", first).code());
        assertEquals(200, active(t, "/v1/offices/" + first, true).status());

        assertEquals("UNIT_IN_USE", active(t, "/v1/org-units/07", false).code());
        assertEquals(200, active(t, "/v1/org-units/0703", false).status());
        assertTrue(org.officeFor("0703").isEmpty());
        assertFalse(call("GET", "/v1/setup/coverage", t, null).body().toString().contains("0703"));
        assertEquals("SCOPE_NOT_ALLOWED", put(t, SELF, 0, "DISTRICT", "0703", "false").code());
        assertEquals("UNIT_IN_USE", active(t, "/v1/org-units/07", false).code()); // its offices are still open
        active(t, "/v1/offices/" + first, false);
        active(t, "/v1/offices/" + second, false);
        assertEquals(200, active(t, "/v1/org-units/07", false).status());
        assertEquals("BAD_VALUE", active(t, "/v1/org-units/0703", true).code()); // parent is closed
        assertEquals(200, active(t, "/v1/org-units/07", true).status());
        assertEquals(200, active(t, "/v1/org-units/0703", true).status());
    }

    @Test @Req("NFR-31")
    void aPhoneOrIdNumberInAReasonIsRefused() throws Exception {
        String t = admin().token();
        String key = "auth.otp.length";
        for (String reason : List.of("call 0612345678", "ID 19850012345 asked", "ring 061 234 5678")) {
            var body = Map.of("scopeLevel", "NATIONAL", "value", "7", "reason", reason);
            assertEquals("PERSONAL_DATA", call("PUT", "/v1/settings/" + key, t, body, "If-Match", "0").code(), reason);
        }
        assertEquals(0, count("SELECT count(*) FROM platform.setting_value"));
        var fine = Map.of("scopeLevel", "NATIONAL", "value", "7", "reason", "tag 706000000000001 lost since 2027-01-01");
        assertEquals(200, call("PUT", "/v1/settings/" + key, t, fine, "If-Match", "0").status());
    }

    @Test @Req({"FR-UR-09", "FR-UR-57", "FR-UR-102"})
    void targetDaysAndMatchCutOffsAreSettings() throws Exception {
        var expected = Map.of("approval.A1.sla-days", "3", "approval.A2.sla-days", "5", "approval.A3.sla-days", "2",
                "approval.A4.sla-days", "5", "match.cutoff.case", "70", "match.cutoff.warning", "50");
        for (var e : expected.entrySet()) {
            var reply = call("GET", "/internal/settings/" + e.getKey(), null, null, "X-Internal-Key", KEY_HEADER);
            assertEquals(e.getValue(), reply.body().path("value").asText(), e.getKey());
        }
        assertEquals("BAD_VALUE", put(admin().token(), "match.cutoff.case", 0, "NATIONAL", "ALL", "101").code());
    }
}
