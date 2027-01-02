package so.molfr.somlits.settings.util;

import java.util.Map;

/** District, then region, then state, then national. Keys are "LEVEL:code". */
public final class Lookup {
    private Lookup() {
    }

    /** Returns the value that applies to the district, or null when only the default applies. */
    public static String find(Map<String, String> values, String districtCode, String stateCode) {
        if (districtCode != null) {
            String[] keys = {
                    "DISTRICT:" + districtCode,
                    "REGION:" + districtCode.substring(0, 2),   // first two digits are the region
                    "STATE:" + stateCode
            };
            for (String key : keys) {
                String value = values.get(key);
                if (value != null) {
                    return value;
                }
            }
        }
        return values.get("NATIONAL:ALL");
    }
}
