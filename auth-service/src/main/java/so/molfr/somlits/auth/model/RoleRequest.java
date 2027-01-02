package so.molfr.somlits.auth.model;

import java.time.Instant;
import so.molfr.somlits.security.ScopeLevel;

/** A role asked for through the API. */
public class RoleRequest {
    private String roleCode;
    private ScopeLevel scopeLevel;
    private String scopeCode;
    private Instant validTo;
    private Boolean acting;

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

    public Instant getValidTo() {
        return validTo;
    }

    public void setValidTo(Instant validTo) {
        this.validTo = validTo;
    }

    public Boolean getActing() {
        return acting;
    }

    public void setActing(Boolean acting) {
        this.acting = acting;
    }
}
