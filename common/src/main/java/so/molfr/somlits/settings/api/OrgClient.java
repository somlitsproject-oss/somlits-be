package so.molfr.somlits.settings.api;

import java.util.Optional;
import java.util.UUID;

public interface OrgClient {
    /** Empty means no office serves the district: callers must block registration. */
    Optional<UUID> officeFor(String districtCode);

    Optional<String> stateOfRegion(String regionCode);
}
