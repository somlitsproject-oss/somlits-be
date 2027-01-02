package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;

/** A row of approval.request. */
public class ApprovalRecord {
    private UUID requestId;
    private Instant createdAt;
    private String typeCode;
    private UUID requesterId;
    private String subjectType;
    private String subjectId;
    private String districtCode;
    private String channel;
    private String deviceId;
    private String checks;
    private String excluded;
    private String status;
    private int round;
    private Instant dueAt;
    private Instant decidedAt;

    public ApprovalRecord() {
    }

    public ApprovalRecord(UUID requestId, Instant createdAt, String typeCode, UUID requesterId, String subjectType, String subjectId, String districtCode, String channel, String deviceId, String checks, String excluded, String status, int round, Instant dueAt, Instant decidedAt) {
        this.requestId = requestId;
        this.createdAt = createdAt;
        this.typeCode = typeCode;
        this.requesterId = requesterId;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.districtCode = districtCode;
        this.channel = channel;
        this.deviceId = deviceId;
        this.checks = checks;
        this.excluded = excluded;
        this.status = status;
        this.round = round;
        this.dueAt = dueAt;
        this.decidedAt = decidedAt;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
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

    public String getChecks() {
        return checks;
    }

    public void setChecks(String checks) {
        this.checks = checks;
    }

    public String getExcluded() {
        return excluded;
    }

    public void setExcluded(String excluded) {
        this.excluded = excluded;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getRound() {
        return round;
    }

    public void setRound(int round) {
        this.round = round;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }
}
