package so.molfr.somlits.auth.model;

import java.time.Instant;
import java.util.UUID;
import so.molfr.somlits.security.ScopeLevel;

public class StaffRole {
    private final UUID assignmentId;
    private final String roleCode;
    private final ScopeLevel scopeLevel;
    private final String scopeCode;
    private final Instant validTo;
    private final boolean acting;

    public StaffRole(UUID assignmentId,
            String roleCode,
            ScopeLevel scopeLevel,
            String scopeCode,
            Instant validTo,
            boolean acting) {
        this.assignmentId = assignmentId;
        this.roleCode = roleCode;
        this.scopeLevel = scopeLevel;
        this.scopeCode = scopeCode;
        this.validTo = validTo;
        this.acting = acting;
    }

    public UUID getAssignmentId() {
        return assignmentId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public ScopeLevel getScopeLevel() {
        return scopeLevel;
    }

    public String getScopeCode() {
        return scopeCode;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public boolean isActing() {
        return acting;
    }
}
