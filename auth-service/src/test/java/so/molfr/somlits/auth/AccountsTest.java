package so.molfr.somlits.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.TestPropertySource;
import so.molfr.somlits.auth.service.AccountService;
import so.molfr.somlits.auth.service.FirstAdminService;
import so.molfr.somlits.auth.client.StaffNumbers;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.DevStaff;
import so.molfr.somlits.test.ServiceTest;

@Import(AccountsTest.Numbers.class)
@TestPropertySource(properties = "somlits.auth.first-admin-object-id=first-admin")
class AccountsTest extends ServiceTest {
    private static final String[] KEY = {"X-Internal-Key", "local-only-internal-key-not-for-production"};

    static class FakeNumbers implements StaffNumbers {
        int issued;
        boolean down;

        @Override
        public String next(String requestKey, String issuedBy) {
            if (down) throw new ApiException("ID_SERVICE_UNAVAILABLE", 503, "down");
            return "STF-%06d".formatted(++issued);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Numbers {
        @Bean @Primary FakeNumbers numbers() { return new FakeNumbers(); }
    }

    @Autowired AccountService accounts;
    @Autowired FakeNumbers numbers;
    @Autowired FirstAdminService firstAdmin;

    @Override
    protected String tables() {
        return "auth.auth_account, auth.staff_profile, auth.login_attempt, auth.otp_challenge, "
                + "auth.refresh_token, auth.role_assignment";
    }

    @BeforeEach
    void reset() {
        numbers.issued = 0;
        numbers.down = false;
    }

    private Staff staff(String role, Scope scope) {
        String subject = UUID.randomUUID().toString();
        UUID id = accounts.linkStaffAccount(null, DevStaff.ISSUER, subject);
        if (role != null) accounts.grantRole(id, role, scope, null, null);
        return new Staff(id, DevStaff.token(subject, clock.instant(), true));
    }

    private static Map<String, Object> role(String code, String level, String area) {
        return Map.of("roleCode", code, "scopeLevel", level, "scopeCode", area);
    }

    private static Map<String, Object> person(String n, Map<String, Object> role) {
        var body = new LinkedHashMap<String, Object>();
        body.put("fullName", "Amina Hassan " + n);
        body.put("nationalId", "NID-" + n);
        body.put("phone", "+2526155500" + n);
        body.put("office", "Baidoa district office");
        body.put("job", "Field officer");
        body.put("entraObjectId", "entra-" + n);
        body.put("roles", List.of(role));
        return body;
    }

    private Reply create(Staff by, Map<String, Object> body) throws Exception {
        return call("POST", "/v1/users", by.token(), body);
    }

    private long accountsStored() {
        return count("SELECT count(*) FROM auth.auth_account");
    }

    @Test @Req("FR-UR-22")
    void otherServicesCreateOwnerAndKeeperAccounts() throws Exception {
        var body = Map.of("personRef", UUID.randomUUID(), "phone", "+252610000001", "kind", "OWNER");
        assertEquals(401, call("POST", "/internal/accounts", null, body).status());
        Reply made = call("POST", "/internal/accounts", null, body, KEY);
        assertEquals(201, made.status());
        Reply again = call("POST", "/internal/accounts", null, body, KEY);
        assertEquals(200, again.status());
        assertEquals(made.body().path("accountId"), again.body().path("accountId"));
        assertEquals("ACCOUNT_EXISTS", call("POST", "/internal/accounts", null,
                Map.of("personRef", UUID.randomUUID(), "phone", "+252610000001", "kind", "OWNER"), KEY).code());
        assertEquals(422, call("POST", "/internal/accounts", null,
                Map.of("personRef", UUID.randomUUID(), "phone", "+252610000002", "kind", "STAFF"), KEY).status());
    }

    @Test @Req({"FR-UR-79", "FR-UR-80", "FR-UR-85"})
    void anAdminCreatesAStaffAccountWithItsNumberAndRoles() throws Exception {
        var chief = staff("R21", Scope.NATIONAL);
        Reply made = create(chief, person("01", role("R03", "DISTRICT", "0703")));
        assertEquals(201, made.status());
        assertEquals("STF-000001", made.body().path("staffNumber").asText());
        Reply me = call("GET", "/v1/me", DevStaff.token("entra-01", clock.instant(), true), null);
        assertEquals("R03", me.body().path("grants").get(0).path("roleCode").asText());
    }

    @Test @Req("FR-UR-81")
    void aNationalIdOrPhoneAlreadyInUseIsRefused() throws Exception {
        var chief = staff("R21", Scope.NATIONAL);
        var role = role("R03", "DISTRICT", "0703");
        assertEquals(201, create(chief, person("01", role)).status());
        accounts.createPinAccount(UUID.randomUUID(), "+252610000009",
                so.molfr.somlits.auth.model.AccountKind.OWNER);
        long before = accountsStored();
        var sameId = person("02", role);
        sameId.put("nationalId", "NID-01");
        assertEquals("NATIONAL_ID_IN_USE", create(chief, sameId).code());
        var samePhone = person("03", role);
        samePhone.put("phone", "+252615550001");
        assertEquals("PHONE_IN_USE", create(chief, samePhone).code());
        var ownerPhone = person("04", role);
        ownerPhone.put("phone", "+252610000009");
        assertEquals("PHONE_IN_USE", create(chief, ownerPhone).code());
        var sameSignIn = person("05", role);
        sameSignIn.put("entraObjectId", "entra-01");
        assertEquals("ACCOUNT_EXISTS", create(chief, sameSignIn).code());
        assertEquals("PHONE_IN_USE", call("POST", "/internal/accounts", null,
                Map.of("personRef", UUID.randomUUID(), "phone", "+252615550001", "kind", "OWNER"), KEY).code());
        assertEquals(before, accountsStored());
    }

    @Test @Req({"FR-UR-79", "FR-UR-82"})
    void creatingStaffStaysWithinTheAdminsPowers() throws Exception {
        var local = staff("R21", Scope.district("0703"));
        var clerk = staff(null, null);
        long before = accountsStored();
        assertEquals(403, create(clerk, person("01", role("R03", "DISTRICT", "0703"))).status());
        assertEquals("OUT_OF_SCOPE", create(local, person("02", role("R03", "DISTRICT", "2201"))).code());
        assertEquals(403, create(local, person("03", role("R21", "DISTRICT", "0703"))).status());
        var noRoles = person("04", role("R03", "DISTRICT", "0703"));
        noRoles.put("roles", List.of());
        assertEquals(422, create(local, noRoles).status());
        var noName = person("05", role("R03", "DISTRICT", "0703"));
        noName.remove("fullName");
        assertEquals(422, create(local, noName).status());
        numbers.down = true;
        assertEquals(503, create(local, person("06", role("R03", "DISTRICT", "0703"))).status());
        assertEquals(before, accountsStored());
    }

    @Test @Req({"FR-UR-93", "FR-UR-105"})
    void anAdminSeesAccountsInTheirAreaOnlyAndEachViewIsRecorded() throws Exception {
        var chief = staff("R21", Scope.NATIONAL);
        var local = staff("R21", Scope.region("07"));
        String near = create(chief, person("01", role("R03", "DISTRICT", "0703"))).body().path("accountId").asText();
        String far = create(chief, person("02", role("R03", "DISTRICT", "2201"))).body().path("accountId").asText();

        Reply one = call("GET", "/v1/users/" + near, local.token(), null);
        assertEquals(200, one.status());
        assertEquals("NID-01", one.body().path("nationalId").asText());
        assertEquals("R03", one.body().path("roles").get(0).path("roleCode").asText());
        assertFalse(one.body().path("roles").get(0).path("assignmentId").asText().isBlank());
        assertEquals(403, call("GET", "/v1/users/" + far, local.token(), null).status());
        assertEquals(403, call("GET", "/v1/users/" + near, staff(null, null).token(), null).status());

        var list = call("GET", "/v1/users", local.token(), null).body().path("items");
        assertEquals(1, list.size());
        assertEquals(near, list.get(0).path("accountId").asText());
        assertFalse(list.get(0).has("nationalId"));
        assertEquals(2, call("GET", "/v1/users", chief.token(), null).body().path("items").size());
        assertEquals(1, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ? AND payload LIKE ?",
                "%ACCOUNT_VIEWED%", "%" + near + "%"));
        assertEquals(0, count("SELECT count(*) FROM outbox.audit_outbox WHERE payload LIKE ?", "%NID-01%"));
    }

    @Test @Req("FR-UR-95")
    void anActingRoleNeedsAnEndDate() throws Exception {
        var chief = staff("R21", Scope.NATIONAL);
        var clerk = staff(null, null);
        var body = new LinkedHashMap<String, Object>(role("R03", "DISTRICT", "0703"));
        body.put("acting", true);
        assertEquals(422, call("POST", "/v1/users/" + clerk.id() + "/roles", chief.token(), body).status());
        body.put("validTo", clock.instant().plus(Duration.ofDays(7)).toString());
        assertEquals(201, call("POST", "/v1/users/" + clerk.id() + "/roles", chief.token(), body).status());
    }

    @Test @Req("NFR-10")
    void theFirstAdministratorIsSetUpOnce() throws Exception {
        firstAdmin.run(null);
        firstAdmin.run(null);
        assertEquals(1, count("SELECT count(*) FROM auth.role_assignment WHERE role_code = 'R21'"));
        Reply me = call("GET", "/v1/me", DevStaff.token("first-admin", clock.instant(), true), null);
        assertEquals("NATIONAL", me.body().path("grants").get(0).path("scope").path("level").asText());
    }

    @Test @Req("NFR-10")
    void staffAreMatchedByTheirEntraObjectId() throws Exception {
        UUID id = accounts.linkStaffAccount(null, DevStaff.ISSUER, "object-123");
        var key = new SecretKeySpec("local-only-staff-key-not-for-production".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
        var claims = JwtClaimsSet.builder().issuer(DevStaff.ISSUER).audience(List.of("somlits"))
                .subject("a-per-application-value").claim("oid", "object-123").claim("amr", List.of("mfa"))
                .issuedAt(clock.instant()).expiresAt(clock.instant().plusSeconds(60)).build();
        String token = new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        assertEquals(id.toString(), call("GET", "/v1/me", token, null).body().path("accountId").asText());
    }
}
