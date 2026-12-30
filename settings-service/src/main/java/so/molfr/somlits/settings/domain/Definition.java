package so.molfr.somlits.settings.domain;

import java.time.Duration;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.ScopeLevel;

/** What a setting is. Durations are ISO-8601 text such as PT15M or P30D. */
public record Definition(String key, Type type, String defaultValue, String min, String max,
                         ScopeLevel lowestLevel, String description) {
    public enum Type { BOOLEAN, INTEGER, DURATION, TEXT }

    public Object parse(String raw) {
        try {
            return switch (type) {
                case BOOLEAN -> {
                    if (!raw.equals("true") && !raw.equals("false")) throw new IllegalArgumentException();
                    yield Boolean.valueOf(raw);
                }
                case INTEGER -> Integer.valueOf(raw);
                case DURATION -> Duration.parse(raw);
                case TEXT -> raw;
            };
        } catch (RuntimeException e) {
            throw new ApiException("BAD_VALUE", 422, key + " needs a " + type + " value");
        }
    }

    /** Refuses a wrong type or a value outside the safe limits. */
    @SuppressWarnings("unchecked")
    public void check(String raw) {
        if (raw == null || raw.isBlank()) throw new ApiException("BAD_VALUE", 422, "A value is required");
        Object v = parse(raw);
        if (min != null && ((Comparable<Object>) v).compareTo(parse(min)) < 0
                || max != null && ((Comparable<Object>) v).compareTo(parse(max)) > 0) {
            throw new ApiException("BAD_VALUE", 422, key + " must be between " + min + " and " + max);
        }
    }

    public boolean allows(ScopeLevel level) {
        return level.ordinal() <= lowestLevel.ordinal();
    }
}
