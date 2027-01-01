package so.molfr.somlits.security;

import java.util.List;
import java.util.UUID;

public record Access(UUID accountId, boolean active, List<Grant> grants) {
    public static final Access NONE = new Access(null, false, List.of());
    /** Auth could not be asked. Told apart from NONE by identity: it must not look like an ended sign-in. */
    public static final Access UNAVAILABLE = new Access(null, false, List.of());
}
