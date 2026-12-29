package so.molfr.somlits.auth.api;

import java.time.Instant;
import java.util.UUID;
import so.molfr.somlits.security.Scope;

/** Trusted calls from other modules. They do not check the signed-in user; the REST layer does. */
public interface AccountClient {
    UUID createPinAccount(UUID personRef, String phone, AccountKind kind);

    UUID linkStaffAccount(UUID personRef, String issuer, String subject);

    UUID grantRole(UUID accountId, String roleCode, Scope scope, Instant validTo, UUID grantedBy);

    void revokeRole(UUID assignmentId, UUID revokedBy);

    void suspend(UUID accountId, String reason, UUID by);
}
