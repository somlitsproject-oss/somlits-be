package so.molfr.somlits.settings.model;

import java.time.Duration;
import so.molfr.somlits.security.ScopeLevel;
import so.molfr.somlits.settings.exception.SettingsException;

/** What a setting is. Durations are ISO-8601 text such as PT15M or P30D. */
public class Definition {
    public enum Type { BOOLEAN, INTEGER, DURATION, TEXT }

    private final String key;
    private final Type type;
    private final String defaultValue;
    private final String min;
    private final String max;
    private final ScopeLevel lowestLevel;
    private final String description;

    public Definition(String key, Type type, String defaultValue, String min, String max,
                      ScopeLevel lowestLevel, String description) {
        this.key = key;
        this.type = type;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.lowestLevel = lowestLevel;
        this.description = description;
    }

    /** Turns the stored text into a Boolean, Integer, Duration or String. */
    public Object parse(String raw) {
        try {
            if (type == Type.BOOLEAN) {
                if (!raw.equals("true") && !raw.equals("false")) {
                    throw new IllegalArgumentException();
                }
                return Boolean.valueOf(raw);
            }
            if (type == Type.INTEGER) {
                return Integer.valueOf(raw);
            }
            if (type == Type.DURATION) {
                return Duration.parse(raw);
            }
            return raw;
        } catch (RuntimeException e) {
            throw new SettingsException("BAD_VALUE", 422, key + " needs a " + type + " value");
        }
    }

    /** Refuses a wrong type or a value outside the safe limits. */
    public void check(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new SettingsException("BAD_VALUE", 422, "A value is required");
        }
        Object value = parse(raw);
        boolean tooLow = min != null && compare(value, parse(min)) < 0;
        boolean tooHigh = max != null && compare(value, parse(max)) > 0;
        if (tooLow || tooHigh) {
            throw new SettingsException("BAD_VALUE", 422, key + " must be between " + min + " and " + max);
        }
    }

    /** Both values have the same type (number, duration, ...), so they can be compared. */
    @SuppressWarnings("unchecked")
    private static int compare(Object first, Object second) {
        return ((Comparable<Object>) first).compareTo(second);
    }

    /** True when the setting may be set for an area of this level. */
    public boolean allows(ScopeLevel level) {
        return level.ordinal() <= lowestLevel.ordinal();
    }

    public String getKey() {
        return key;
    }

    public Type getType() {
        return type;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public String getMin() {
        return min;
    }

    public String getMax() {
        return max;
    }

    public ScopeLevel getLowestLevel() {
        return lowestLevel;
    }

    public String getDescription() {
        return description;
    }
}
