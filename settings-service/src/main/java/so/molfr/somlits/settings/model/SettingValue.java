package so.molfr.somlits.settings.model;

/** The value of a setting in one area. */
public class SettingValue {
    private final String scopeLevel;
    private final String scopeCode;
    private final String value;
    private final int version;

    public SettingValue(String scopeLevel, String scopeCode, String value, int version) {
        this.scopeLevel = scopeLevel;
        this.scopeCode = scopeCode;
        this.value = value;
        this.version = version;
    }

    public String getScopeLevel() {
        return scopeLevel;
    }

    public String getScopeCode() {
        return scopeCode;
    }

    public String getValue() {
        return value;
    }

    public int getVersion() {
        return version;
    }
}
