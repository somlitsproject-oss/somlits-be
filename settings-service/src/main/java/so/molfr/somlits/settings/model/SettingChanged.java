package so.molfr.somlits.settings.model;

import so.molfr.somlits.security.Scope;

/** Published after a setting changes, so the cached value is dropped. */
public class SettingChanged {
    private final String key;
    private final Scope scope;

    public SettingChanged(String key, Scope scope) {
        this.key = key;
        this.scope = scope;
    }

    public String getKey() {
        return key;
    }

    public Scope getScope() {
        return scope;
    }
}
