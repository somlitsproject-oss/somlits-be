package so.molfr.somlits.id.model;

/** Where a number is issued for. Parts a kind does not need are null. */
public class IdScope {
    private final String region;
    private final String district;
    private final String country;

    public IdScope(String region, String district, String country) {
        this.region = region;
        this.district = district;
        this.country = country;
    }

    public static IdScope none() {
        return new IdScope(null, null, null);
    }

    public static IdScope region(String region) {
        return new IdScope(region, null, null);
    }

    public String getRegion() {
        return region;
    }

    public String getDistrict() {
        return district;
    }

    public String getCountry() {
        return country;
    }
}
