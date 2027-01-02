package so.molfr.somlits.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.auth.service.CleanupService;
import so.molfr.somlits.auth.client.SmsSender;
import so.molfr.somlits.auth.client.StaffNumbers;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.test.ServiceTest;

@Import(AccountLifecycleTest.Fakes.class)
class AccountLifecycleTest extends ServiceTest {
    private static final String[] KEY = {"X-Internal-Key", "local-only-internal-key-not-for-production"};
    private static final String PHONE = "+252610000001";
    private static final String NEW_PHONE = "+252610000002";
    private static final String PIN = "4821";

    static class Codes implements SmsSender {
        final Map<String, String> sent = new ConcurrentHashMap<>();

        @Override
        public void sendCode(String phone, String code) { sent.put(phone, code); }
    }

    static class Numbers implements StaffNumbers {
        int issued;

        @Override
        public String next(String requestKey, String issuedBy) { return "STF-%06d".formatted(++issued); }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean Codes codes() { return new Codes(); }
        @Bean @Primary Numbers testNumbers() { return new Numbers(); }
    }

    @Autowired AccountService accounts;
    @Autowired Codes codes;
    @Autowired Numbers numbers;
    @Autowired CleanupService cleanup;

    @Override
    protected String tables() {
        return "auth.auth_account, auth.staff_profile, auth.account_history, auth.login_attempt, "
                + "auth.otp_challenge, auth.refresh_token, auth.role_assignment";
    }

    @BeforeEach
    void reset() {
        codes.sent.clear();
        numbers.issued = 0;
    }

    private Staff staff(String role, Scope scope) {
        String subject = UUID.randomUUID().toString();
        UUID id = accounts.linkStaffAccount(null, DevStaff.ISSUER, subject);
        if (role != null) accounts.grantRole(id, role, scope, null, null);
        return new Staff(id, DevStaff.token(subject, clock.instant(), true));
    }

    private Staff admin() { return staff("R21", Scope.NATIONAL); }

    private static Map<String, Object> person(String n) {
        var body = new LinkedHashMap<String, Object>();
        body.put("fullName", "Amina Hassan " + n);
        body.put("nationalId", "NID-" + n);
        body.put("phone", "+2526155500" + n);
        body.put("office", "Baidoa district office");
        body.put("job", "Field officer");
        body.put("entraObjectId", "entra-" + n);
        body.put("roles", List.of(Map.of("roleCode", "R03", "scopeLevel", "DISTRICT", "scopeCode", "0703")));
        return body;
    }

    private String create(Staff by, String n) throws Exception {
        return call("POST", "/v1/users", by.token(), person(n)).body().path("accountId").asText();
    }

    private String pinAccount(String kind) throws Exception {
        return call("POST", "/internal/accounts", null,
                Map.of("personRef", UUID.randomUUID(), "phone", PHONE, "kind", kind), KEY)
                .body().path("accountId").asText();
    }

    private String code(String phone) throws Exception {
        clock.advance(Duration.ofSeconds(1));
        call("POST", "/v1/auth/otp", null, Map.of("phone", phone));
        return codes.sent.get(phone);
    }

    private Reply login(String phone) throws Exception {
        return call("POST", "/v1/auth/pin-login", null, Map.of("phone", phone, "pin", PIN));
    }

    private String signIn() throws Exception {
        String ticket = call("POST", "/v1/auth/otp/verify", null, Map.of("phone", PHONE, "code", code(PHONE)))
                .body().path("ticket").asText();
        call("POST", "/v1/auth/pin", null, Map.of("ticket", ticket, "pin", PIN));
        return login(PHONE).body().path("accessToken").asText();
    }

    @Test @Req("FR-UR-100")
    void aClosedStaffAccountStaysButCannotBeUsedOrReopened() throws Exception {
        var chief = admin();
        String id = create(chief, "01");
        String token = DevStaff.token("entra-01", clock.instant(), true);
        var why = Map.of("reason", "Left the job");
        assertEquals("SELF_ACTION", call("POST", "/v1/users/" + chief.id() + "/close", chief.token(), why).code());
        assertEquals(204, call("POST", "/v1/users/" + id + "/close", chief.token(), why).status());
        assertFalse(call("GET", "/v1/me", token, null).status() == 200);
        assertEquals("ACCOUNT_CLOSED", call("POST", "/v1/users/" + id + "/unsuspend", chief.token(), why).code());
        assertEquals("ACCOUNT_CLOSED", call("POST", "/v1/users/" + id + "/suspend", chief.token(), why).code());
        assertEquals("CLOSED", call("GET", "/v1/users/" + id, chief.token(), null).body().path("status").asText());
        assertEquals(1, count("SELECT count(*) FROM auth.staff_profile"));
    }

    @Test @Req("FR-UR-54")
    void aKeeperAccountStopsAtItsEndDateOrWhenRemoved() throws Exception {
        String id = pinAccount("KEEPER");
        String token = signIn();
        var until = Map.of("validUntil", clock.instant().plus(Duration.ofDays(1)).toString());
        assertEquals(401, call("PUT", "/internal/accounts/" + id + "/end-date", null, until).status());
        assertEquals(204, call("PUT", "/internal/accounts/" + id + "/end-date", null, until, KEY).status());
        assertEquals(200, login(PHONE).status());
        clock.advance(Duration.ofDays(2));
        assertEquals(403, login(PHONE).status());
        assertFalse(call("GET", "/v1/me", token, null).status() == 200);
        assertEquals(204, call("PUT", "/internal/accounts/" + id + "/end-date", null, Map.of(), KEY).status());
        assertEquals(200, login(PHONE).status());
        assertEquals(204, call("POST", "/internal/accounts/" + id + "/close", null,
                Map.of("reason", "Owner request"), KEY).status());
        assertEquals(403, login(PHONE).status());
        assertEquals("NOT_ALLOWED", call("POST", "/internal/accounts/" + admin().id() + "/close", null,
                Map.of("reason", "x"), KEY).code());
    }

    @Test @Req("FR-UR-48")
    void theRegistryGivesOwnersAndKeepersTheirRole() throws Exception {
        String id = pinAccount("KEEPER");
        var role = Map.of("roleCode", "R01A", "scopeLevel", "DISTRICT", "scopeCode", "0703");
        Reply first = call("POST", "/internal/accounts/" + id + "/roles", null, role, KEY);
        assertEquals(200, first.status());
        assertEquals(first.body(), call("POST", "/internal/accounts/" + id + "/roles", null, role, KEY).body());
        assertEquals(1, count("SELECT count(*) FROM auth.role_assignment"));
        assertEquals("ROLE_NOT_ALLOWED", call("POST", "/internal/accounts/" + id + "/roles", null,
                Map.of("roleCode", "R03", "scopeLevel", "DISTRICT", "scopeCode", "0703"), KEY).code());
        assertEquals("NOT_ALLOWED",
                call("POST", "/internal/accounts/" + staff(null, null).id() + "/roles", null, role, KEY).code());
    }

    @Test @Req({"FR-UR-66", "FR-UR-73"})
    void aPhoneChangeNeedsThePinAndACodeSentToTheNewNumber() throws Exception {
        String id = pinAccount("OWNER");
        String token = signIn();
        create(admin(), "09");
        assertEquals("INVALID_CREDENTIALS", call("POST", "/v1/me/phone", token,
                Map.of("phone", NEW_PHONE, "code", code(NEW_PHONE), "pin", "9999")).code());
        assertEquals("OTP_INVALID", call("POST", "/v1/me/phone", token,
                Map.of("phone", NEW_PHONE, "code", "000000x", "pin", PIN)).code());
        assertEquals("PHONE_IN_USE", call("POST", "/v1/me/phone", token,
                Map.of("phone", "+252615550009", "code", code("+252615550009"), "pin", PIN)).code());
        assertEquals(204, call("POST", "/v1/me/phone", token,
                Map.of("phone", NEW_PHONE, "code", code(NEW_PHONE), "pin", PIN)).status());
        assertEquals(401, call("GET", "/v1/me", token, null).status());
        assertEquals(401, login(PHONE).status());
        assertEquals(200, login(NEW_PHONE).status());
        assertEquals(1, count("SELECT count(*) FROM auth.account_history WHERE phone = ?", PHONE));
        assertEquals(204, call("POST", "/internal/accounts/" + id + "/phone", null,
                Map.of("phone", PHONE, "code", code(PHONE)), KEY).status());
        assertEquals(200, login(PHONE).status());
    }

    @Test @Req("FR-UR-96")
    void anAdminCorrectsStaffDetailsAndTheOldOnesAreKept() throws Exception {
        var chief = admin();
        String id = create(chief, "01");
        create(chief, "02");
        var body = person("01");
        body.put("office", "Bay regional office");
        body.put("phone", "+252615550002");
        assertEquals("PHONE_IN_USE", call("PUT", "/v1/users/" + id, chief.token(), body).code());
        body.put("phone", "+252615550003");
        assertEquals(403, call("PUT", "/v1/users/" + id, staff("R21", Scope.region("22")).token(), body).status());
        assertEquals(204, call("PUT", "/v1/users/" + id, chief.token(), body).status());
        Reply now = call("GET", "/v1/users/" + id, chief.token(), null);
        assertEquals("Bay regional office", now.body().path("office").asText());
        assertEquals("+252615550003", now.body().path("phone").asText());
        assertEquals(1, count("SELECT count(*) FROM auth.account_history WHERE office = ?",
                "Baidoa district office"));
        assertEquals(0, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ?", "%Bay regional%"));
    }

    @Test @Req("FR-UR-93")
    void auditorsAndHelpDeskReadButDoNotChange() throws Exception {
        var chief = admin();
        String id = create(chief, "01");
        var auditor = staff("R22", Scope.NATIONAL);
        var desk = staff("R23", Scope.district("0703"));
        assertEquals("NID-01",
                call("GET", "/v1/users/" + id, auditor.token(), null).body().path("nationalId").asText());
        Reply seen = call("GET", "/v1/users/" + id, desk.token(), null);
        assertEquals(200, seen.status());
        assertTrue(seen.body().path("nationalId").isNull() || seen.body().path("nationalId").isMissingNode());
        assertEquals(1, call("GET", "/v1/users", desk.token(), null).body().path("items").size());
        for (var reader : List.of(auditor, desk)) {
            assertEquals(403, call("POST", "/v1/users", reader.token(), person("05")).status());
            assertEquals(403, call("POST", "/v1/users/" + id + "/close", reader.token(),
                    Map.of("reason", "x")).status());
        }
        assertEquals(403, call("GET", "/v1/users/" + id, staff("R23", Scope.district("2201")).token(), null)
                .status());
        assertEquals(403, call("GET", "/v1/users/" + UUID.randomUUID(), staff(null, null).token(), null).status());
    }

    @Test @Req("FR-UR-81")
    void staffAreAddedInBulkWithAnErrorForEachBadRow() throws Exception {
        var chief = admin();
        var twin = person("02");
        twin.put("nationalId", "NID-01");
        var blank = person("03");
        blank.remove("fullName");
        var rows = List.of(person("01"), twin, blank, person("04"));
        Reply check = call("POST", "/v1/users/bulk", chief.token(), Map.of("checkOnly", true, "users", rows));
        assertEquals(200, check.status());
        assertEquals("NATIONAL_ID_IN_USE", check.body().path("rows").get(1).path("error").asText());
        assertEquals("BAD_VALUE", check.body().path("rows").get(2).path("error").asText());
        assertEquals(0, count("SELECT count(*) FROM auth.staff_profile"));
        assertEquals(0, numbers.issued);
        Reply done = call("POST", "/v1/users/bulk", chief.token(), Map.of("users", rows));
        assertEquals("STF-000001", done.body().path("rows").get(0).path("staffNumber").asText());
        assertEquals(2, count("SELECT count(*) FROM auth.staff_profile"));
        assertEquals(403, call("POST", "/v1/users/bulk", staff(null, null).token(), Map.of("users", rows)).status());
    }

    @Test @Req("FR-UR-55")
    void oldSignInCountersAreRemovedButABlockedPinStaysBlocked() throws Exception {
        pinAccount("OWNER");
        signIn();
        call("POST", "/v1/auth/pin-login", null, Map.of("phone", NEW_PHONE, "pin", PIN));
        admin.update("UPDATE auth.login_attempt SET lock_count = 3 WHERE phone = ?", PHONE);
        admin.update("UPDATE auth.login_attempt SET lock_count = 1 WHERE phone = ?", NEW_PHONE);
        clock.advance(Duration.ofDays(31));
        cleanup.run();
        assertEquals(1, count("SELECT count(*) FROM auth.login_attempt"));
        assertEquals("PIN_RESET_REQUIRED", login(PHONE).code());
    }
}
