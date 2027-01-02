package so.molfr.somlits.approval.model;

import java.time.Instant;
import java.util.UUID;
import so.molfr.somlits.security.ScopeLevel;

public class Assignment {
    private UUID requestId;
    private String tier;
    private String typeCode;
    private String roleCode;
    private ScopeLevel scopeLevel;
    private String scopeCode;
    private UUID accountId;
    private Instant activeFrom;
    private Instant dueAt;

    public Assignment() {
    }

    public Assignment(UUID requestId, String tier, String typeCode, String roleCode, ScopeLevel scopeLevel, String scopeCode, UUID accountId, Instant activeFrom, Instant dueAt) {
        this.requestId = requestId;
        this.tier = tier;
        this.typeCode = typeCode;
        this.roleCode = roleCode;
        this.scopeLevel = scopeLevel;
        this.scopeCode = scopeCode;
        this.accountId = accountId;
        this.activeFrom = activeFrom;
        this.dueAt = dueAt;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public void setRequestId(UUID requestId) {
        this.requestId = requestId;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        this.tier = tier;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public ScopeLevel getScopeLevel() {
        return scopeLevel;
    }

    public void setScopeLevel(ScopeLevel scopeLevel) {
        this.scopeLevel = scopeLevel;
    }

    public String getScopeCode() {
        return scopeCode;
    }

    public void setScopeCode(String scopeCode) {
        this.scopeCode = scopeCode;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public Instant getActiveFrom() {
        return activeFrom;
    }

    public void setActiveFrom(Instant activeFrom) {
        this.activeFrom = activeFrom;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }
}
