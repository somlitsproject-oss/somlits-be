package so.molfr.somlits.security;

import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Who is calling, as decided by the server for this request. */
public final class Caller {
    private Caller() {}

    public static Optional<CallerToken> token() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof CallerToken callerToken) return Optional.of(callerToken);
        return Optional.empty();
    }

    public static Access access() {
        Optional<CallerToken> token = token();
        if (token.isEmpty()) throw new AccessDeniedException("Not signed in");
        return token.get().access();
    }

    public static boolean has(String role, Scope target, RegionStates regionStates) {
        for (Grant grant : access().grants()) {
            if (grant.roleCode().equals(role) && grant.scope().covers(target, regionStates)) return true;
        }
        return false;
    }

    /** Throws unless the caller holds the role over the target area. */
    public static void require(String role, Scope target, RegionStates regionStates) {
        if (!has(role, target, regionStates)) {
            throw new AccessDeniedException("Role " + role + " does not cover " + target.level() + " " + target.code());
        }
    }
}
