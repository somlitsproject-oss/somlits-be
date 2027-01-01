package so.molfr.somlits.settings.api;

import java.util.Optional;
import java.util.UUID;
import so.molfr.somlits.security.RegionStates;

public interface OrgClient extends RegionStates {
    /** Empty means no office serves the district: callers must block registration. */
    Optional<UUID> officeFor(String districtCode);
}
