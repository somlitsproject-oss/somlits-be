package so.molfr.somlits.auth.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.NewRole;
import so.molfr.somlits.auth.model.NewStaff;
import so.molfr.somlits.auth.model.StaffDetails;
import so.molfr.somlits.auth.model.StaffRole;
import so.molfr.somlits.auth.model.StaffSummary;
import so.molfr.somlits.auth.repository.AccountRepository;
import so.molfr.somlits.auth.repository.RoleRepository;
import so.molfr.somlits.auth.repository.StaffRepository;

/** Staff accounts with their STAFFDB details: create, update, view and list. */
@Service
public class StaffAccountService {
    private static final int PAGE_SIZE = 100;

    private final AccountService accountService;
    private final AccountRepository accountRepository;
    private final StaffRepository staffRepository;
    private final RoleRepository roleRepository;
    private final Clock clock;
    private final AuditClient audit;

    public StaffAccountService(AccountService accountService, AccountRepository accountRepository,
                               StaffRepository staffRepository, RoleRepository roleRepository, Clock clock,
                               AuditClient audit) {
        this.accountService = accountService;
        this.accountRepository = accountRepository;
        this.staffRepository = staffRepository;
        this.roleRepository = roleRepository;
        this.clock = clock;
        this.audit = audit;
    }

    /** Refuses a sign-in, national ID or phone already in use, before a staff number is asked for. */
    public void refuseDuplicates(NewStaff staff) {
        if (accountRepository.signInExists(staff.getIssuer(), staff.getSubject())) {
            throw new AuthException("ACCOUNT_EXISTS", 422, "This sign-in already has an account");
        }
        if (staffRepository.nationalIdExists(staff.getNationalId())) {
            throw new AuthException("NATIONAL_ID_IN_USE", 422, "This national ID already has an account");
        }
        if (accountRepository.phoneExists(staff.getPhone()) || staffRepository.phoneExists(staff.getPhone())) {
            throw new AuthException("PHONE_IN_USE", 422, "This phone already has an account");
        }
    }

    /** Account, details and roles are saved together or not at all. */
    @Transactional
    public UUID create(NewStaff staff, String staffNumber, UUID by) {
        accountRepository.lockPhone(staff.getPhone());
        refuseDuplicates(staff);
        UUID id = accountService.linkStaffAccount(null, staff.getIssuer(), staff.getSubject());
        try {
            staffRepository.insert(id, staffNumber, staff, by, clock.instant());
        } catch (DuplicateKeyException e) {
            throw new AuthException("ACCOUNT_EXISTS", 422, "An account with these details already exists");
        }
        for (NewRole role : staff.getRoles()) {
            accountService.grantRole(id, role.getRoleCode(), role.getScope(), role.getValidTo(), role.isActing(), by);
        }
        return id;
    }

    /** Corrects the details and keeps the old ones (FR-UR-96). Roles are changed separately. */
    @Transactional
    public void update(UUID accountId, String fullName, String nationalId, String phone, String office, String job,
                       UUID by) {
        accountRepository.lockPhone(phone);
        accountService.requireOpen(accountId);
        if (!staffRepository.exists(accountId)) {
            throw new AuthException("NOT_FOUND", 404, "No staff details for this account");
        }
        if (staffRepository.nationalIdTakenByOther(nationalId, accountId)) {
            throw new AuthException("NATIONAL_ID_IN_USE", 422, "This national ID already has an account");
        }
        if (accountRepository.phoneTakenByOther(phone, accountId)) {
            throw new AuthException("PHONE_IN_USE", 422, "This phone already has an account");
        }
        staffRepository.keepOldDetails(accountId, by, clock.instant());
        staffRepository.update(accountId, fullName, nationalId, phone, office, job);
        audit.record(AuditEvent.of("ACCOUNT_UPDATED").record("ACCOUNT", accountId).build());
    }

    @Transactional
    public StaffDetails view(UUID accountId) {
        List<StaffRole> roles = roleRepository.findStaffRoles(accountId);
        StaffDetails details = staffRepository.findDetails(accountId, roles);
        if (details == null) {
            throw new AuthException("NOT_FOUND", 404, "No such account");
        }
        audit.record(AuditEvent.of("ACCOUNT_VIEWED").record("ACCOUNT", accountId).build());
        return details;
    }

    /** Up to 100 staff accounts in staff number order, starting after the given number. */
    @Transactional
    public List<StaffSummary> page(String after) {
        audit.record(AuditEvent.of("ACCOUNT_LIST_VIEWED").build());
        return staffRepository.findPage(after, PAGE_SIZE);
    }

    public boolean isFullPage(List<StaffSummary> page) {
        return page.size() == PAGE_SIZE;
    }
}
