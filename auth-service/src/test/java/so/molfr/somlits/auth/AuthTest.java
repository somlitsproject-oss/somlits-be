package so.molfr.somlits.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import so.molfr.somlits.auth.infra.Tokens;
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
@org.springframework.test.context.TestPropertySource(properties = "somlits.auth.max-codes-per-hour=5")
class AuthTest extends ServiceTest {
    static final String PHONE = "+252610000001";

    static class CapturingSms implements SmsSender {
        final Map<String, String> codes = new java.util.concurrent.ConcurrentHashMap<>();
        volatile boolean failing, insideTransaction;

        @Override public void sendCode(String phone, String code) {
            insideTransaction = org.springframework.transaction.support.TransactionSynchronizationManager
                    .isActualTransactionActive();
            if (failing) throw new IllegalStateException("gateway down");
            codes.put(phone, code);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Sms {
        @Bean CapturingSms sms() { return new CapturingSms(); }
    }

    @Autowired CapturingSms sms;
    @Autowired AccountClient accounts;
    @Autowired Tokens tokens;
    @Autowired so.molfr.somlits.auth.app.Cleanup cleanup;

    @Override
    protected String tables() {
        return "auth.auth_account, auth.login_attempt, auth.otp_challenge, auth.refresh_token, auth.role_assignment";
    }

    @BeforeEach
    void forgetCodes() {
        sms.codes.clear();
        sms.failing = false;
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
        UUID worker = owner();
        accounts.grantRole(worker, "R07", region("07"), null, null);
        String url = "/internal/access?issuer=somlits&subject=" + worker;
        assertEquals(401, call("GET", url, admin().token(), null).status());
        assertEquals("R07", call("GET", url, null, null, "X-Internal-Key", "local-only-internal-key-not-for-production")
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
        clock.advance(Duration.ofSeconds(31));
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

    private Reply grant(Staff by, UUID to, String role, Scope scope) throws Exception {
        return call("POST", "/v1/users/" + to + "/roles", by.token(),
                Map.of("roleCode", role, "scopeLevel", scope.level(), "scopeCode", scope.code()));
    }

    private Reply change(Staff by, UUID account, String what) throws Exception {
        return call("POST", "/v1/users/" + account + "/" + what, by.token(), Map.of("reason", "test"));
    }

    private long liveTokens(UUID account) {
        return count("SELECT count(*) FROM auth.refresh_token WHERE account_id = ? "
                + "AND used_at IS NULL AND revoked_at IS NULL", account);
    }

    @Test @Req("NFR-10")
    void ourOwnTokensNeverSpeakForStaffAccounts() throws Exception {
        var chief = admin();
        String forged = tokens.access(chief.id(), UUID.randomUUID(), Duration.ofMinutes(5));
        assertEquals(401, call("GET", "/v1/me", forged, null).status());
        assertEquals(0, call("GET", "/internal/access?issuer=somlits&subject=" + chief.id(), null, null,
                "X-Internal-Key", "local-only-internal-key-not-for-production").body().path("grants").size());
    }

    @Test @Req("NFR-10")
    void aSharedSecretCannotMakeTokens() throws Exception {
        var key = new javax.crypto.spec.SecretKeySpec(
                "local-only-token-secret-not-for-production".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "HmacSHA256");
        var claims = JwtClaimsSet.builder().issuer("somlits").audience(java.util.List.of("somlits"))
                .subject(owner().toString()).issuedAt(clock.instant())
                .expiresAt(clock.instant().plus(Duration.ofMinutes(5))).build();
        String forged = new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        assertEquals(401, call("GET", "/v1/me", forged, null).status());
    }

    @Test @Req("FR-UR-83")
    void pinAccountsTakeOnlyCommunityRoles() throws Exception {
        var chief = admin();
        UUID farmer = owner();
        assertEquals("ROLE_NOT_ALLOWED", grant(chief, farmer, "R21", Scope.NATIONAL).code());
        assertEquals("ROLE_NOT_ALLOWED", grant(chief, farmer, "R03", region("07")).code());
        assertEquals(201, grant(chief, farmer, "R07", region("07")).status());
    }

    @Test @Req("FR-UR-96")
    void onlyANationalAdminSuspendsAnAccountWithNoArea() throws Exception {
        var chief = admin();
        var local = staff("R21", Scope.district("0703"));
        UUID farmer = owner();
        assertEquals(403, change(local, farmer, "suspend").status());
        assertEquals(204, change(chief, farmer, "suspend").status());
        assertEquals(403, change(local, farmer, "unsuspend").status());
        assertEquals(204, change(chief, farmer, "unsuspend").status());
        assertEquals("ACTIVE", admin.queryForObject(
                "SELECT status FROM auth.auth_account WHERE account_id = ?", String.class, farmer));
    }

    @Test @Req("FR-UR-79")
    void onlyANationalAdminGivesOrRemovesTheAdminRole() throws Exception {
        var chief = admin();
        var local = staff("R21", Scope.district("0703"));
        var clerk = staff(null, null);
        assertEquals(403, grant(local, clerk.id(), "R21", Scope.district("0703")).status());
        Reply granted = grant(chief, clerk.id(), "R21", Scope.district("0703"));
        assertEquals(201, granted.status());
        String url = "/v1/users/" + clerk.id() + "/roles/" + granted.body().path("assignmentId").asText();
        assertEquals(403, call("DELETE", url, local.token(), null).status());
        assertEquals(204, call("DELETE", url, chief.token(), null).status());
    }

    @Test @Req("FR-UR-55")
    void threeLocksInADayNeedANewPin() throws Exception {
        owner();
        setPin("4821");
        for (int lock = 0; lock < 3; lock++) {
            for (int i = 0; i < 5; i++) assertEquals(401, login(PHONE, "0001").status());
            clock.advance(Duration.ofMinutes(16));
        }
        assertEquals("PIN_RESET_REQUIRED", login(PHONE, "4821").code());
        clock.advance(Duration.ofDays(2));
        assertEquals("PIN_RESET_REQUIRED", login(PHONE, "4821").code());
        setPin("7392");
        assertEquals(200, login(PHONE, "7392").status());
    }

    /** A trigger holds the new token back, so the other action arrives in the middle. */
    private void duringTokenInsert(Callable<Integer> request, ThrowingAction other) throws Exception {
        admin.execute("CREATE OR REPLACE FUNCTION public.slow() RETURNS trigger LANGUAGE plpgsql "
                + "AS 'BEGIN PERFORM pg_sleep(2); RETURN NEW; END'");
        admin.execute("CREATE TRIGGER slow BEFORE INSERT ON auth.refresh_token "
                + "FOR EACH ROW EXECUTE FUNCTION public.slow()");
        try (var pool = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var running = pool.submit(request);
            Thread.sleep(800);
            other.run();
            running.get();
        } finally {
            admin.execute("DROP TRIGGER slow ON auth.refresh_token");
        }
    }

    private interface ThrowingAction { void run() throws Exception; }

    @Test @Req({"FR-UR-54", "FR-UR-106"})
    void nothingSurvivesASuspensionOrLogoutThatArrivesMidway() throws Exception {
        UUID farmer = owner();
        setPin("4821");
        var session = login(PHONE, "4821").body();
        var refresh = Map.of("refreshToken", session.path("refreshToken").asText());
        String access = session.path("accessToken").asText();
        duringTokenInsert(() -> call("POST", "/v1/auth/refresh", null, refresh).status(),
                () -> call("POST", "/v1/auth/logout", access, null));
        assertEquals(0, liveTokens(farmer), "after logout during a refresh");

        duringTokenInsert(() -> login(PHONE, "4821").status(), () -> accounts.suspend(farmer, "test", null));
        assertEquals(0, liveTokens(farmer), "after suspension during a sign-in");
    }


    private long audited(String action, UUID account) {
        return count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ? AND payload LIKE ?",
                "%\"" + action + "\"%", "%" + account + "%");
    }

    private Reply refresh(Object token) throws Exception {
        return call("POST", "/v1/auth/refresh", null, Map.of("refreshToken", token));
    }

    private Reply requestCode(String phone) throws Exception {
        return call("POST", "/v1/auth/otp", null, Map.of("phone", phone));
    }

    @Test @Req("NFR-08")
    void codesHaveAnOverallHourlyLimit() throws Exception {
        for (int i = 0; i < 5; i++) assertEquals(202, requestCode("+25261000010" + i).status());
        assertEquals(429, requestCode("+252610000200").status());
    }

    @Test @Req("FR-UR-22")
    void theSmsIsSentOutsideTheTransactionAndAFailedSendDoesNotCount() throws Exception {
        owner();
        requestCode(PHONE);
        assertFalse(sms.insideTransaction);
        String first = sms.codes.get(PHONE);
        sms.failing = true;
        for (int i = 0; i < 4; i++) assertEquals(503, requestCode(PHONE).status());
        sms.failing = false;
        assertEquals(200, call("POST", "/v1/auth/otp/verify", null, Map.of("phone", PHONE, "code", first)).status());
    }

    @Test @Req({"FR-UR-99", "FR-UR-105"})
    void theTrailNamesWhoWasLockedRefusedOrCopied() throws Exception {
        UUID farmer = owner();
        setPin("4821");
        var token = login(PHONE, "4821").body().path("refreshToken").asText();
        refresh(token);
        clock.advance(Duration.ofSeconds(31));
        refresh(token);
        assertEquals(1, audited("TOKEN_REUSED", farmer));
        for (int i = 0; i < 6; i++) login(PHONE, "0001");
        assertEquals(1, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ? AND payload LIKE ?",
                "%SIGN_IN%DENIED%", "%" + farmer + "%"));
        clock.advance(Duration.ofMinutes(16));
        accounts.suspend(farmer, "test", null);
        assertEquals("ACCOUNT_SUSPENDED", login(PHONE, "4821").code());
        assertEquals(2, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ? AND payload LIKE ?",
                "%SIGN_IN%DENIED%", "%" + farmer + "%"));
    }

    @Test
    void thePinTicketLookupHasAnIndex() {
        assertEquals(1, count("SELECT count(*) FROM pg_indexes WHERE schemaname = 'auth' "
                + "AND indexdef LIKE '%(ticket_hash)%'"));
    }

    @Test
    void oldCodesAndTokensAreRemoved() throws Exception {
        owner();
        setPin("4821");
        login(PHONE, "4821");
        cleanup.run();
        assertEquals(1, count("SELECT count(*) FROM auth.refresh_token"), "live ones stay");
        clock.advance(Duration.ofDays(61));
        cleanup.run();
        assertEquals(0, count("SELECT count(*) FROM auth.refresh_token"));
        assertEquals(0, count("SELECT count(*) FROM auth.otp_challenge"));
    }

    @Test @Req("FR-UR-82")
    void madeUpAreasRolesAndDatesAreRefused() throws Exception {
        var chief = admin();
        var state = staff("R21", new Scope(so.molfr.somlits.security.ScopeLevel.STATE, "SW"));
        UUID clerk = staff(null, null).id();
        assertEquals(422, grant(state, clerk, "R13", Scope.district("7")).status());
        assertEquals(422, grant(chief, clerk, "R13", Scope.district("zzzz")).status());
        assertEquals(422, grant(chief, clerk, "R99", Scope.NATIONAL).status());
        assertEquals(422, call("POST", "/v1/users/" + clerk + "/roles", chief.token(), Map.of("roleCode", "R14",
                "scopeLevel", "NATIONAL", "validTo", "2000-01-01T00:00:00Z")).status());
    }

    @Test
    void aVeryLongReasonIsRefused() throws Exception {
        var chief = admin();
        assertEquals(422, call("POST", "/v1/users/" + staff(null, null).id() + "/suspend", chief.token(),
                Map.of("reason", "a".repeat(501))).status());
    }

    @Test @Req("FR-UR-106")
    void logoutStopsTheAccessTokenToo() throws Exception {
        owner();
        setPin("4821");
        String access = login(PHONE, "4821").body().path("accessToken").asText();
        assertEquals(204, call("POST", "/v1/auth/logout", access, null).status());
        assertEquals(401, call("GET", "/v1/me", access, null).status());
    }

    @Test @Req("FR-UR-106")
    void aSessionEndsAfterNinetyDaysHoweverOftenItIsRenewed() throws Exception {
        owner();
        setPin("4821");
        String token = login(PHONE, "4821").body().path("refreshToken").asText();
        for (int i = 0; i < 3; i++) {
            clock.advance(Duration.ofDays(29));
            Reply next = refresh(token);
            assertEquals(200, next.status());
            token = next.body().path("refreshToken").asText();
        }
        clock.advance(Duration.ofDays(29));
        assertEquals(401, refresh(token).status());
    }

    @Test @Req("FR-UR-106")
    void aRetryAfterALostReplyKeepsTheUserSignedIn() throws Exception {
        owner();
        setPin("4821");
        String token = login(PHONE, "4821").body().path("refreshToken").asText();
        String lost = refresh(token).body().path("refreshToken").asText();
        Reply retry = refresh(token);
        assertEquals(200, retry.status());
        // The replaced token turning up means two people hold this session, so it ends for both.
        assertEquals(401, refresh(lost).status());
        assertEquals(401, refresh(retry.body().path("refreshToken").asText()).status());
    }

    @Test @Req("FR-UR-105")
    void removingARoleTwiceAtOnceRecordsItOnce() throws Exception {
        UUID clerk = staff(null, null).id();
        UUID role = accounts.grantRole(clerk, "R13", Scope.NATIONAL, null, null);
        parallel(10, i -> () -> {
            try {
                accounts.revokeRole(role, null);
            } catch (so.molfr.somlits.common.ApiException alreadyGone) {
                return false;
            }
            return true;
        });
        assertEquals(1, audited("ROLE_REVOKED", clerk));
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
