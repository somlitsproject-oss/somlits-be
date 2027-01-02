package so.molfr.somlits.sync.model;

import java.util.UUID;

public class Assignment {
    private UUID officerId;
    private String district;

    public Assignment() {
    }

    public Assignment(UUID officerId, String district) {
        this.officerId = officerId;
        this.district = district;
    }

    public UUID getOfficerId() {
        return officerId;
    }

    public void setOfficerId(UUID officerId) {
        this.officerId = officerId;
    }

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }
}
