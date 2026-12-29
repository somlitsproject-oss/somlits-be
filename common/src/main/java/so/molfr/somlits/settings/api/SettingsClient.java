package so.molfr.somlits.settings.api;

public interface SettingsClient {
    <T> T get(Key<T> key);

    <T> T get(Key<T> key, String districtCode);
}
