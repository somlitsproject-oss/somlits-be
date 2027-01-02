package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.KeyPair;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.test.TestDatabase;

class DeviceTest extends SyncTestBase {
    @Test
    @Req("FR-UR-87")
    void aTabletIsAddedWithItsOwnNumber() throws Exception {
        String number = addTablet("R58N123ABC");
        assertEquals("RECEIVED", call("GET", "/v1/devices/" + number, manager.token(), null).body().path("status").asText());
        assertEquals("DEVICE_EXISTS",
                call("POST", "/v1/devices", manager.token(), Map.of("serial", "R58N123ABC", "model", "x")).code());
        assertEquals(1, call("GET", "/v1/devices", manager.token(), null).body().path("items").size());
        assertEquals(1, audited("SYNC_DEVICE_ADDED"));
    }

    @Test
    @Req("FR-UR-86")
    void onlyTheNationalAdministratorManagesTablets() throws Exception {
        assertEquals(403, call("POST", "/v1/devices", officer.token(), Map.of("serial", "a", "model", "b")).status());
        String number = addTablet("S1");
        Staff district = users.add("R21", Scope.district("0703"), clock.instant());
        assertEquals(403, call("POST", "/v1/devices/" + number + "/enrol", district.token(), Map.of()).status());
        assertEquals(403, call("GET", "/v1/devices", officer.token(), null).status());
    }

    @Test
    @Req("FR-UR-86")
    void enrolAssignAndKeyMakeATabletActive() throws Exception {
        String number = addTablet("S1");
        KeyPair keys = newKeys();
        assertEquals("BAD_STATUS", assign(number, officer, "0703").code());
        assertEquals("enrol-" + number, admin(number, "enrol", Map.of()).body().path("enrolmentCode").asText());
        assertEquals("NOT_YOUR_DEVICE", registerKey(number, officer, keys).code());
        assertEquals(200, assign(number, officer, "0703").status());
        Staff other = users.add("R03", Scope.district("0703"), clock.instant());
        assertEquals("NOT_YOUR_DEVICE", registerKey(number, other, keys).code());
        assertEquals("ACTIVE", registerKey(number, officer, keys).body().path("status").asText());
        assertEquals("KEY_ALREADY_SET", registerKey(number, officer, newKeys()).code());
        assertEquals(1, audited("SYNC_DEVICE_KEY_REGISTERED"));
        assertEquals(4, count("SELECT count(*) FROM sync.device_history WHERE device = ?", number));
    }

    @Test
    @Req("FR-UR-88")
    void onlyTheAssignedOfficerWithTheTabletKeyGetsIn() throws Exception {
        Tablet tablet = activeTablet(officer);
        assertEquals(200, hello(tablet, 1, 0).status());

        KeyPair real = tablet.keys;
        tablet.keys = newKeys();
        assertEquals("BAD_SIGNATURE", hello(tablet, 1, 0).code());
        tablet.keys = real;

        tablet.officer = users.add("R03", Scope.district("0703"), clock.instant());
        assertEquals("NOT_YOUR_DEVICE", hello(tablet, 1, 0).code());

        tablet.officer = officer;
        tablet.number = "TAB-9999";
        assertEquals("DEVICE_UNKNOWN", hello(tablet, 1, 0).code());
    }

    @Test
    @Req("FR-UR-96")
    void movingATabletDropsTheOldOfficersKey() throws Exception {
        Tablet tablet = activeTablet(officer);
        Staff next = users.add("R03", Scope.district("0703"), clock.instant());
        assertEquals("ENROLLED", assign(tablet.number, next, "0703").body().path("status").asText());
        assertEquals("NOT_YOUR_DEVICE", hello(tablet, 1, 0).code());
        tablet.officer = next;
        assertEquals("DEVICE_BLOCKED", hello(tablet, 1, 0).code());
    }

    @Test
    @Req("FR-UR-97")
    void aLostTabletIsBlockedAtOnceAndWiped() throws Exception {
        Tablet tablet = activeTablet(officer);
        assertEquals("LOST", admin(tablet.number, "lost", Map.of()).body().path("status").asText());
        assertEquals("DEVICE_BLOCKED", hello(tablet, 1, 0).code());
        assertEquals(List.of(tablet.number), management.wiped);
        assertEquals("BAD_STATUS", assign(tablet.number, officer, "0703").code());
        assertEquals(1, audited("SYNC_DEVICE_LOST"));
    }

    @Test
    @Req("FR-UR-96")
    void aRetiredTabletStaysOut() throws Exception {
        Tablet tablet = activeTablet(officer);
        assertEquals("RETIRED", admin(tablet.number, "retire", Map.of()).body().path("status").asText());
        assertEquals("DEVICE_BLOCKED", hello(tablet, 1, 0).code());
    }

    @Test
    @Req("FR-UR-98")
    void helloGivesTheLimitsAndRecordsTheSync() throws Exception {
        Tablet tablet = activeTablet(officer);
        Reply reply = hello(tablet, 3, 7);
        assertEquals(24, reply.body().path("warnHours").asInt());
        assertEquals(7, reply.body().path("remindDays").asInt());
        assertEquals(14, reply.body().path("blockDays").asInt());
        assertEquals(7, reply.body().path("medicineListDays").asInt());
        assertEquals(30, reply.body().path("otherListDays").asInt());
        assertEquals(NOW.toString(), reply.body().path("serverTime").asText());
        var device = call("GET", "/v1/devices/" + tablet.number, manager.token(), null).body();
        assertEquals(7, device.path("waiting").asInt());
        assertEquals(3, device.path("appVersion").asInt());
    }

    @Test
    @Req("NFR-03")
    void theApplicationAccountCannotRewriteTabletHistory() throws Exception {
        addTablet("S1");
        var properties = TestDatabase.properties();
        JdbcTemplate app = new JdbcTemplate(new DriverManagerDataSource(
                properties.get("SOMLITS_DB_URL"), "somlits_app", "local-only"));
        assertThrows(DataAccessException.class, () -> app.update("UPDATE sync.device_history SET event = 'x'"));
        assertThrows(DataAccessException.class, () -> app.update("DELETE FROM sync.device_history"));
    }
}
