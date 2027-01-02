package so.molfr.somlits.auth.service;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.auth.repository.AccountRepository;
import so.molfr.somlits.auth.repository.RoleRepository;
import so.molfr.somlits.platform.StaffIssuer;
import so.molfr.somlits.security.Scope;

/**
 * Runs at start-up. Nobody can create the first account through the API, so the person named in
 * configuration becomes the national administrator. Does nothing once any national administrator exists.
 */
@Service
public class FirstAdminService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(FirstAdminService.class);

    private final AccountService accountService;
    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final ObjectProvider<StaffIssuer> staffIssuer;
    private final String objectId;

    public FirstAdminService(AccountService accountService, AccountRepository accountRepository,
                             RoleRepository roleRepository, ObjectProvider<StaffIssuer> staffIssuer,
                             @Value("${somlits.auth.first-admin-object-id:}") String objectId) {
        this.accountService = accountService;
        this.accountRepository = accountRepository;
        this.roleRepository = roleRepository;
        this.staffIssuer = staffIssuer;
        this.objectId = objectId;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (objectId.isBlank()) {
            return;
        }
        StaffIssuer issuer = staffIssuer.getIfAvailable();
        if (issuer == null) {
            log.warn("SECURITY first administrator not set up: staff sign-in is not configured");
            return;
        }
        // Two copies of the service starting together queue here.
        roleRepository.lockFirstAdmin();
        if (roleRepository.nationalAdminExists()) {
            return;
        }
        UUID id = accountRepository.findStaffAccountId(issuer.issuer(), objectId);
        if (id == null) {
            id = accountService.linkStaffAccount(null, issuer.issuer(), objectId);
        }
        accountService.grantRole(id, "R21", Scope.NATIONAL, null, null);
        log.warn("SECURITY first national administrator set up: account {}", id);
    }
}
