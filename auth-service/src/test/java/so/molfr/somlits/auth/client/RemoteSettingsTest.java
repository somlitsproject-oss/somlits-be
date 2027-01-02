package so.molfr.somlits.auth.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.settings.api.Key;

class RemoteSettingsTest {
    @Test
    void valuesOutsideSafeLimitsArePulledBackIn() {
        assertEquals(5, RemoteSettings.safe(Key.PIN_MAX_ATTEMPTS, "100"));
        assertEquals(6, RemoteSettings.safe(Key.OTP_LENGTH, "1"));
        assertEquals(Duration.ofHours(1), RemoteSettings.safe(Key.ACCESS_TTL, "P30D"));
        assertEquals(Duration.ofMinutes(1), RemoteSettings.safe(Key.PIN_LOCK, "PT0S"));
        assertEquals(3, RemoteSettings.safe(Key.OTP_MAX_SENDS, "not a number"));
        assertEquals(4, RemoteSettings.safe(Key.PIN_MAX_ATTEMPTS, "4"));
    }
}
