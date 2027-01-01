package so.molfr.somlits.security;

import java.util.Optional;

/** Says which state a region belongs to. */
public interface RegionStates {
    Optional<String> stateOfRegion(String regionCode);

    /** For checks on the whole country, where no region is looked up. */
    RegionStates NONE = regionCode -> Optional.empty();
}
