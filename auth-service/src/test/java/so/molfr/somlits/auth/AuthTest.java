package so.molfr.somlits.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.test.ServiceTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import so.molfr.somlits.auth.api.AccountClient;
import so.molfr.somlits.auth.app.SmsSender;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.auth.api.AccountKind;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;

@Import(AuthTest.Sms.class)
class AuthTest extends ServiceTest {
    static final String PHONE = "+252610000001";

    static class CapturingSms implements SmsSender {
        final Map<String, String> codes = new java.util.concurrent.ConcurrentHashMap<>();
        @Override public void sendCode(String phone, String code) { codes.put(phone, code); }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Sms {
        @Bean CapturingSms sms() { return new CapturingSms(); }
    }

    @Autowired CapturingSms sms;
    @Autowired AccountClient accounts;

    @Override
    protected String tables() {
        return "auth.auth_account, auth.login_attempt, auth.otp_challenge, auth.refresh_token, auth.role_assignment";
    }

    @BeforeEach
    void forgetCodes() {
        sms.codes.clear();
    }

    private Staff staff(String role, Scope scope) {
        String subject = UUID.randomUUID().toString();
        UUID id = accounts.linkStaffAccount(UUID.randomUUID(), DevStaff.ISSUER, subject);
        if (role != null) accounts.grantRole(id, role, scope, null, null);
        return new Staff(id, DevStaff.token(subject, clock.instant(), true));
    }

    private Staff admin() {
        return staff("R21", Scope.NATIONAL);
    }

    private static Scope region(String code) {
        return Scope.region(code);
    }

    private int grants(Staff who) throws Exception {
        return call("GET", "/v1/me", who.token(), null).body().path("grants").size();
    }

    @Test @Req("NFR-08")
    void otherServicesAskWithTheInternalKey() throws Exception {
        var chief = admin();
        String url = "/internal/access?issuer=somlits&subject=" + chief.id();
        assertEquals(401, call("GET", url, chief.token(), null).status());
        assertEquals("R21", call("GET", url, null, null, "X-Internal-Key", "local-only-internal-key-not-for-production")
                .body().path("grants").get(0).path("roleCode").asText());
    }

    private UUID owner() {
        return accounts.createPinAccount(UUID.randomUUID(), PHONE, AccountKind.OWNER);
    }

    private String ticket() throws Exception {
        assertEquals(202, call("POST", "/v1/auth/otp", null, Map.of("phone", PHONE)).status());
        return call("POST", "/v1/auth/otp/verify", null, Map.of("phone", PHONE, "code", sms.codes.get(PHONE)))
                .body().path("ticket").asText();
    }

    private void setPin(String pin) throws Exception {
        assertEquals(204, call("POST", "/v1/auth/pin", null, Map.of("ticket", ticket(), "pin", pin)).status());
    }

    private Reply login(String phone, String pin) throws Exception {
        return call("POST", "/v1/auth/pin-login", null, Map.of("phone", phone, "pin", pin));
    }

    @Test @Req({"FR-UR-22", "FR-UR-24", "FR-UR-66"})
    void codeWorksOnceAndOnlyHashesAreStored() throws Exception {
        owner();
        setPin("4821");
        String code = sms.codes.get(PHONE);
        assertEquals("OTP_INVALID",
                call("POST", "/v1/auth/otp/verify", null, Map.of("phone", PHONE, "code", code)).code());
        call("POST", "/v1/auth/otp", null, Map.of("phone", PHONE));
        clock.advance(Duration.ofMinutes(6));
        assertEquals("OTP_INVALID", call("POST", "/v1/auth/otp/verify", null,
                Map.of("phone", PHONE, "code", sms.codes.get(PHONE))).code());
        call("POST", "/v1/auth/otp", null, Map.of("phone", PHONE));
        assertEquals("TOO_MANY_CODES", call("POST", "/v1/auth/otp", null, Map.of("phone", PHONE)).code());
        assertEquals("WEAK_PIN", call("POST", "/v1/auth/pin", null, Map.of("ticket", "x", "pin", "1234")).code());
        assertTrue(admin.queryForObject("SELECT pin_hash FROM auth.auth_account", String.class).startsWith("$2"));
        assertEquals(0, count("SELECT count(*) FROM auth.otp_challenge WHERE code_hash = ?", code));
        assertEquals(0, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ?",
                "%" + PHONE + "%"));
    }

    @Test @Req("FR-UR-55")
    void fiveWrongPinsLockUntilTheTimePasses() throws Exception {
        owner();
        setPin("4821");
        Reply wrong = login(PHONE, "0001");
        assertEquals("INVALID_CREDENTIALS", wrong.code());
        assertEquals(wrong.body().path("detail"), login("+252619999999", "0001").body().path("detail"));
        for (int i = 0; i < 4; i++) assertEquals(401, login(PHONE, "0001").status());
        Reply locked = login(PHONE, "4821");
        assertEquals("LOCKED", locked.code());
        assertTrue(Long.parseLong(locked.retryAfter()) > 0);
        clock.advance(Duration.ofMinutes(16));
        assertEquals(200, login(PHONE, "4821").status());
    }

    @Test @Req("FR-UR-55")
    void parallelGuessesCannotSkipTheLock() throws Exception {
        owner();
        setPin("4821");
        var codes = parallel(20, i -> () -> login(PHONE, "0001").code());
        assertEquals(5, codes.stream().filter("INVALID_CREDENTIALS"::equals).count());
        assertEquals(15, codes.stream().filter("LOCKED"::equals).count());
    }

    @Test @Req("FR-UR-106")
    void tokensRotateAndReuseEndsTheSession() throws Exception {
        owner();
        setPin("4821");
        var session = login(PHONE, "4821").body();
        String access = session.path("accessToken").asText();
        String refresh = session.path("refreshToken").asText();
        assertEquals(200, call("GET", "/v1/me", access, null).status());
        assertEquals(401, call("GET", "/v1/me", access.substring(0, access.length() - 4) + "AAAA", null).status());
        Reply rotated = call("POST", "/v1/auth/refresh", null, Map.of("refreshToken", refresh));
        assertEquals(200, rotated.status());
        assertNotEquals(refresh, rotated.body().path("refreshToken").asText());
        assertEquals(401, call("POST", "/v1/auth/refresh", null, Map.of("refreshToken", refresh)).status());
        assertEquals(401, call("POST", "/v1/auth/refresh", null,
                Map.of("refreshToken", rotated.body().path("refreshToken").asText())).status());

        var second = login(PHONE, "4821").body();
        assertEquals(204, call("POST", "/v1/auth/logout", second.path("accessToken").asText(), null).status());
        assertEquals(401, call("POST", "/v1/auth/refresh", null,
                Map.of("refreshToken", second.path("refreshToken").asText())).status());
        clock.advance(Duration.ofMinutes(16));
        assertEquals(401, call("GET", "/v1/me", access, null).status());
    }

    @Test @Req({"FR-UR-82", "FR-UR-83", "FR-UR-93"})
    void rolesStayInsideTheGrantersArea() throws Exception {
        var supervisor = staff("R21", region("07"));
        var clerk = staff(null, null);
        String url = "/v1/users/" + clerk.id() + "/roles";
        assertEquals("OUT_OF_SCOPE", call("POST", url, supervisor.token(),
                Map.of("roleCode", "R13", "scopeLevel", "DISTRICT", "scopeCode", "2201")).code());
        assertEquals("SELF_GRANT", call("POST", "/v1/users/" + supervisor.id() + "/roles", supervisor.token(),
                Map.of("roleCode", "R13", "scopeLevel", "DISTRICT", "scopeCode", "0703")).code());
        var ok = Map.of("roleCode", "R13", "scopeLevel", "DISTRICT", "scopeCode", "0703");
        Reply granted = call("POST", url, supervisor.token(), ok);
        assertEquals(201, granted.status());
        assertEquals("ROLE_CONFLICT", call("POST", url, supervisor.token(),
                Map.of("roleCode", "R22", "scopeLevel", "DISTRICT", "scopeCode", "0703")).code());
        assertEquals(403, call("POST", url, clerk.token(), ok).status());

        Function none = new Function();
        assertTrue(Scope.district("0703").covers(Scope.district("0703"), none));
        assertFalse(Scope.district("0703").covers(Scope.district("0704"), none));
        assertTrue(Scope.NATIONAL.covers(Scope.district("2201"), none));
    }

    static class Function implements java.util.function.Function<String, Optional<String>> {
        @Override public Optional<String> apply(String region) { return Optional.empty(); }
    }

    @Test @Req({"FR-UR-54", "FR-UR-95", "FR-UR-96"})
    void removalSuspensionAndEndDatesStopAccess() throws Exception {
        var chief = admin();
        var auditor = staff(null, null);
        accounts.grantRole(auditor.id(), "R22", Scope.NATIONAL, clock.instant().plus(Duration.ofHours(1)), chief.id());
        assertEquals(1, grants(auditor));
        clock.advance(Duration.ofHours(2));
        assertEquals(0, grants(auditor));

        var other = admin();
        assertEquals(1, grants(other));
        var me = admin();
        assertEquals(204, call("POST", "/v1/users/" + other.id() + "/suspend", me.token(),
                Map.of("reason", "left the ministry")).status());
        assertEquals(403, call("GET", "/v1/me", other.token(), null).status());
    }

    @Test @Req({"NFR-10", "FR-UR-106"})
    void staffNeedAnAccountMfaAndTheRightIssuer() throws Exception {
        assertEquals(403, call("GET", "/v1/me", DevStaff.token("nobody", clock.instant(), true), null).status());
        String subject = "no-mfa";
        accounts.linkStaffAccount(UUID.randomUUID(), DevStaff.ISSUER, subject);
        assertEquals(403, call("GET", "/v1/me", DevStaff.token(subject, clock.instant(), false), null).status());
        assertEquals(401, call("GET", "/v1/me", DevStaff.token("https://evil.example", "somlits", subject,
                clock.instant(), true, Duration.ofHours(1)), null).status());
        assertEquals(401, call("GET", "/v1/me", DevStaff.token(DevStaff.ISSUER, "other-app", subject,
                clock.instant(), true, Duration.ofHours(1)), null).status());
    }
}
