package so.molfr.somlits.id.domain;

public record IdScope(String region, String district, String country) {
    public static IdScope none() { return new IdScope(null, null, null); }
    public static IdScope region(String region) { return new IdScope(region, null, null); }
}
