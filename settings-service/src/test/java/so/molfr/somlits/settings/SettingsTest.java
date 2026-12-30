package so.molfr.somlits.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import so.molfr.somlits.test.ServiceTest;
import so.molfr.somlits.security.Scope;
import org.junit.jupiter.api.BeforeEach;
import so.molfr.somlits.settings.app.OrgService;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.test.FakeAccess;
import org.springframework.beans.factory.annotation.Autowired;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.settings.api.CodeListClient;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

@Import(FakeAccess.Config.class)
class SettingsTest extends ServiceTest {
    private static final String SELF = "registration.self-service.enabled";

    @Autowired SettingsClient settings;
    @Autowired CodeListClient codeLists;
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
                new OrgService.OrgUnit("S1", "STATE", "Test State", null, true),
                new OrgService.OrgUnit("07", "REGION", "Region 07", "S1", true),
                new OrgService.OrgUnit("22", "REGION", "Region 22", "S1", true),
                new OrgService.OrgUnit("0703", "DISTRICT", "District 0703", "07", true),
                new OrgService.OrgUnit("2201", "DISTRICT", "District 2201", "22", true),
                new OrgService.OrgUnit("2202", "DISTRICT", "District 2202", "22", true)));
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
        assertEquals("VERSION_CONFLICT", put(t, pin, 0, "NATIONAL", "ALL", "6").code());
        var both = parallel(2, i -> () -> put(t, pin, 1, "NATIONAL", "ALL", "7").status());
        assertEquals(List.of(200, 409), both.stream().sorted().toList());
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
        long revision = species.stream().mapToLong(CodeListClient.CodeItem::revision).max().orElseThrow();
        var donkey = Map.of("labelSo", "Dameer", "labelEn", "Donkey", "active", false, "reason", "test");
        assertEquals(200, call("PUT", "/v1/code-lists/species/items/DONKEY", t, donkey).status());
        assertFalse(codeLists.isActive("species", "DONKEY"));
        var changes = call("GET", "/v1/code-lists/species?since=" + revision, t, null).body();
        assertEquals(1, changes.size());
        assertEquals("BAD_VALUE", call("PUT", "/v1/code-lists/species/items/X", t,
                Map.of("labelEn", "only english", "reason", "test")).code());
    }
}
