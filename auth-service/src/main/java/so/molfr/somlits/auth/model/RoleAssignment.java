package so.molfr.somlits.auth.model;

import java.util.UUID;
import so.molfr.somlits.security.Scope;

public class RoleAssignment {
    private final UUID assignmentId;
    private final UUID accountId;
    private final String roleCode;
    private final Scope scope;

    public RoleAssignment(UUID assignmentId, UUID accountId, String roleCode, Scope scope) {
        this.assignmentId = assignmentId;
        this.accountId = accountId;
        this.roleCode = roleCode;
        this.scope = scope;
    }

    public UUID getAssignmentId() {
        return assignmentId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public Scope getScope() {
        return scope;
    }
}
