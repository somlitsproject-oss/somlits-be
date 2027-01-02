package so.molfr.somlits.approval;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import so.molfr.somlits.approval.client.RemoteSettings;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.OrgClient;
import so.molfr.somlits.settings.api.SettingsClient;

/** A test may set a value; anything else goes to the real client, whose service is not running. */
class FakeSettings implements SettingsClient, OrgClient {
    final Map<String, String> values = new HashMap<>();
    private final RemoteSettings real;

    FakeSettings(RemoteSettings real) {
        this.real = real;
    }

    @Override
    public <T> T get(Key<T> key) {
        return get(key, null);
    }

    @Override
    public <T> T get(Key<T> key, String districtCode) {
        String value = values.get(key.name());
        if (value == null) {
            return real.get(key, districtCode);
        }
        if (key.type() == Boolean.class) {
            return key.type().cast(Boolean.valueOf(value));
        }
        return key.type().cast(Integer.valueOf(value));
    }

    @Override
    public Optional<String> stateOfRegion(String regionCode) {
        return Optional.empty();
    }

    @Override
    public Optional<UUID> officeFor(String districtCode) {
        return Optional.empty();
    }
}
