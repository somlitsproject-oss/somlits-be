package so.molfr.somlits.approval.model;

import java.util.List;
import java.util.UUID;

public class NewApproval {
    private String requestKey;
    private String typeCode;
    private UUID requesterId;
    private String subjectType;
    private String subjectId;
    private String districtCode;
    private String channel;
    private String deviceId;
    private List<Check> checks;
    private List<UUID> excludedApprovers;

    public NewApproval() {
    }

    public NewApproval(String requestKey, String typeCode, UUID requesterId, String subjectType, String subjectId, String districtCode, String channel, String deviceId, List<Check> checks, List<UUID> excludedApprovers) {
        this.requestKey = requestKey;
        this.typeCode = typeCode;
        this.requesterId = requesterId;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.districtCode = districtCode;
        this.channel = channel;
        this.deviceId = deviceId;
        this.checks = checks;
        this.excludedApprovers = excludedApprovers;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public UUID getRequesterId() {
        return requesterId;
    }

    public void setRequesterId(UUID requesterId) {
        this.requesterId = requesterId;
    }

    public String getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(String subjectType) {
        this.subjectType = subjectType;
    }

    public String getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(String subjectId) {
        this.subjectId = subjectId;
    }

    public String getDistrictCode() {
        return districtCode;
    }

    public void setDistrictCode(String districtCode) {
        this.districtCode = districtCode;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public List<Check> getChecks() {
        return checks;
    }

    public void setChecks(List<Check> checks) {
        this.checks = checks;
    }

    public List<UUID> getExcludedApprovers() {
        return excludedApprovers;
    }

    public void setExcludedApprovers(List<UUID> excludedApprovers) {
        this.excludedApprovers = excludedApprovers;
    }
}
