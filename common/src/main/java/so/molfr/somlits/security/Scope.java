package so.molfr.somlits.security;

import java.util.Optional;

/** An area a role applies to, or the area of a record. National code is "ALL". */
public record Scope(ScopeLevel level, String code) {
    public static final Scope NATIONAL = new Scope(ScopeLevel.NATIONAL, "ALL");

    public static Scope region(String code) { return new Scope(ScopeLevel.REGION, code); }
    public static Scope district(String code) { return new Scope(ScopeLevel.DISTRICT, code); }

    /** True when a role held over this area may act on the target area. */
    public boolean covers(Scope target, RegionStates regionStates) {
        if (level == ScopeLevel.NATIONAL) return true;
        boolean targetHasRegion = target.level == ScopeLevel.REGION || target.level == ScopeLevel.DISTRICT;
        if (level == ScopeLevel.STATE) {
            if (equals(target)) return true;
            if (!targetHasRegion) return false;
            String region = target.code.substring(0, 2);
            Optional<String> state = regionStates.stateOfRegion(region);
            return state.isPresent() && code.equals(state.get());
        }
        if (level == ScopeLevel.REGION) return targetHasRegion && target.code.startsWith(code);
        return equals(target);
    }
}
