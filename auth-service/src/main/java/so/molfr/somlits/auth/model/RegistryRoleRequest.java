package so.molfr.somlits.auth.model;

import so.molfr.somlits.security.ScopeLevel;

/** The registry gives an owner or keeper role. */
public class RegistryRoleRequest {
    private String roleCode;
    private ScopeLevel scopeLevel;
    private String scopeCode;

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
}
