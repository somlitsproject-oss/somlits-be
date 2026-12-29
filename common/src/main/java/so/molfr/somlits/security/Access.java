package so.molfr.somlits.security;

import java.util.List;
import java.util.UUID;

public record Access(UUID accountId, boolean active, List<Grant> grants) {
    public static final Access NONE = new Access(null, false, List.of());
}
