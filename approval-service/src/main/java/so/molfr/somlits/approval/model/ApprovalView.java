package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class ApprovalView {
    private UUID requestId;
    private String typeCode;
    private String status;
    private int round;
    private UUID requesterId;
    private String subjectType;
    private String subjectId;
    private String districtCode;
    private Instant createdAt;
    private Instant dueAt;
    private boolean canDecide;
    private List<Check> checks;
    private List<DecisionRecord> decisions;
    private List<HistoryEntry> history;

    public ApprovalView() {
    }

    public ApprovalView(UUID requestId, String typeCode, String status, int round, UUID requesterId, String subjectType, String subjectId, String districtCode, Instant createdAt, Instant dueAt, boolean canDecide, List<Check> checks, List<DecisionRecord> decisions, List<HistoryEntry> history) {
        this.requestId = requestId;
        this.typeCode = typeCode;
        this.status = status;
        this.round = round;
        this.requesterId = requesterId;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.districtCode = districtCode;
        this.createdAt = createdAt;
        this.dueAt = dueAt;
        this.canDecide = canDecide;
        this.checks = checks;
        this.decisions = decisions;
        this.history = history;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public boolean isCanDecide() {
        return canDecide;
    }

    public void setCanDecide(boolean canDecide) {
        this.canDecide = canDecide;
    }

    public List<Check> getChecks() {
        return checks;
    }

    public void setChecks(List<Check> checks) {
        this.checks = checks;
    }

    public List<DecisionRecord> getDecisions() {
        return decisions;
    }

    public void setDecisions(List<DecisionRecord> decisions) {
        this.decisions = decisions;
    }

    public List<HistoryEntry> getHistory() {
        return history;
    }

    public void setHistory(List<HistoryEntry> history) {
        this.history = history;
    }
}
