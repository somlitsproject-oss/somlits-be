package so.molfr.somlits.auth.model;

import java.time.Instant;
import so.molfr.somlits.security.Scope;

/** A role that has been checked and may be given. */
public class NewRole {
    private final String roleCode;
    private final Scope scope;
    private final Instant validTo;
    private final boolean acting;

    public NewRole(String roleCode, Scope scope, Instant validTo, boolean acting) {
        this.roleCode = roleCode;
        this.scope = scope;
        this.validTo = validTo;
        this.acting = acting;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public Scope getScope() {
        return scope;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public boolean isActing() {
        return acting;
    }
}
