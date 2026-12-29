package so.molfr.somlits.security;

import java.util.Optional;
import java.util.function.Function;

/** An area a role applies to, or the area of a record. National code is "ALL". */
public record Scope(ScopeLevel level, String code) {
    public static final Scope NATIONAL = new Scope(ScopeLevel.NATIONAL, "ALL");

    public static Scope region(String code) { return new Scope(ScopeLevel.REGION, code); }
    public static Scope district(String code) { return new Scope(ScopeLevel.DISTRICT, code); }

    /** True when a role held over this area may act on the target area. */
    public boolean covers(Scope target, Function<String, Optional<String>> stateOfRegion) {
        if (level == ScopeLevel.NATIONAL) return true;
        boolean hasRegion = target.level == ScopeLevel.REGION || target.level == ScopeLevel.DISTRICT;
        return switch (level) {
            case STATE -> equals(target)
                    || hasRegion && stateOfRegion.apply(target.code.substring(0, 2)).map(code::equals).orElse(false);
            case REGION -> hasRegion && target.code.startsWith(code);
            default -> equals(target);
        };
    }
}
