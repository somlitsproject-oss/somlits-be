package so.molfr.somlits.auth.app;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.platform.StaffIssuer;
import so.molfr.somlits.security.Scope;

/**
 * Nobody can create the first account through the API, so the person named in configuration becomes
 * the national administrator. Does nothing once any national administrator exists.
 */
@Component
public class FirstAdmin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);

    private final Accounts accounts;
    private final JdbcClient db;
    private final ObjectProvider<StaffIssuer> staff;
    private final String objectId;

    FirstAdmin(Accounts accounts, JdbcClient db, ObjectProvider<StaffIssuer> staff,
               @Value("${somlits.auth.first-admin-object-id:}") String objectId) {
        this.accounts = accounts;
        this.db = db;
        this.staff = staff;
        this.objectId = objectId;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (objectId.isBlank()) return;
        StaffIssuer issuer = staff.getIfAvailable();
        if (issuer == null) {
            log.warn("SECURITY first administrator not set up: staff sign-in is not configured");
            return;
        }
        // Two copies of the service starting together queue here.
        db.sql("SELECT pg_advisory_xact_lock(hashtext('first-admin'))").query((rs, i) -> 0).single();
        if (db.sql("""
                SELECT count(*) FROM auth.role_assignment
                WHERE role_code = 'R21' AND scope_level = 'NATIONAL' AND revoked_at IS NULL""")
                .query(Long.class).single() > 0) {
            return;
        }
        Optional<java.util.UUID> existing = db.sql("SELECT account_id FROM auth.auth_account WHERE external_issuer = ? AND external_subject = ?")
                .params(issuer.issuer(), objectId).query(java.util.UUID.class).optional();
        java.util.UUID id;
        if (existing.isPresent()) id = existing.get();
        else id = accounts.linkStaffAccount(null, issuer.issuer(), objectId);
        accounts.grantRole(id, "R21", Scope.NATIONAL, null, null);
        log.warn("SECURITY first national administrator set up: account {}", id);
    }
}
