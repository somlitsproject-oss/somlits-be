package so.molfr.somlits.settings.domain;

import java.util.Map;
import java.util.Optional;

/** District, then region, then state, then national. Keys are "LEVEL:code". */
public final class Lookup {
    private Lookup() {}

    public static Optional<String> find(Map<String, String> values, String districtCode, String stateCode) {
        if (districtCode != null) {
            for (String k : new String[] {"DISTRICT:" + districtCode, "REGION:" + districtCode.substring(0, 2),
                    "STATE:" + stateCode}) {
                String v = values.get(k);
                if (v != null) return Optional.of(v);
            }
        }
        return Optional.ofNullable(values.get("NATIONAL:ALL"));
    }
}
