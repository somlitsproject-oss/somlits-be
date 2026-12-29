package so.molfr.somlits.security;

import java.util.Optional;
import java.util.function.Function;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/** Who is calling, as decided by the server for this request. */
public final class Caller {
    private Caller() {}

    public static Optional<CallerToken> token() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof CallerToken t
                ? Optional.of(t) : Optional.empty();
    }

    public static Access access() {
        return token().map(CallerToken::access).orElseThrow(() -> new AccessDeniedException("Not signed in"));
    }

    public static boolean has(String role, Scope target, Function<String, Optional<String>> stateOfRegion) {
        return access().grants().stream()
                .anyMatch(g -> g.roleCode().equals(role) && g.scope().covers(target, stateOfRegion));
    }

    /** Throws unless the caller holds the role over the target area. */
    public static void require(String role, Scope target, Function<String, Optional<String>> stateOfRegion) {
        if (!has(role, target, stateOfRegion)) {
            throw new AccessDeniedException("Role " + role + " does not cover " + target.level() + " " + target.code());
        }
    }
}
