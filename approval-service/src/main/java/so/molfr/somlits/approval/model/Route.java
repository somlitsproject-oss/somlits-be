package so.molfr.somlits.approval.model;

import java.util.UUID;
import so.molfr.somlits.security.ScopeLevel;

public class Route {
    private String typeCode;
    private String tier;
    private String roleCode;
    private ScopeLevel scopeLevel;
    private UUID accountId;

    public Route() {
    }

    public Route(String typeCode, String tier, String roleCode, ScopeLevel scopeLevel, UUID accountId) {
        this.typeCode = typeCode;
        this.tier = tier;
        this.roleCode = roleCode;
        this.scopeLevel = scopeLevel;
        this.accountId = accountId;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        this.tier = tier;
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

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }
}
