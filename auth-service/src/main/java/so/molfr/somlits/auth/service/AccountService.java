package so.molfr.somlits.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.AccessAccount;
import so.molfr.somlits.auth.model.AccountKind;
import so.molfr.somlits.auth.model.AccountStatus;
import so.molfr.somlits.auth.model.DatedGrant;
import so.molfr.somlits.auth.model.FoundAccount;
import so.molfr.somlits.auth.model.RoleAssignment;
import so.molfr.somlits.auth.repository.AccountRepository;
import so.molfr.somlits.auth.repository.RefreshTokenRepository;
import so.molfr.somlits.auth.repository.RoleRepository;
import so.molfr.somlits.auth.repository.StaffRepository;
import so.molfr.somlits.auth.security.Tokens;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.AccessClient;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;
import so.molfr.somlits.security.ScopeLevel;

/**
 * Accounts and roles, and the answer to "what may this user do, and where?".
 * These methods do not check the signed-in user; the caller does that.
 */
@Service
public class AccountService implements AccessClient {
    private static final Duration CACHE_TIME = Duration.ofSeconds(60);
    private static final int MAX_REASON = 500;

    /** Roles the BRS puts on the Farmers Portal, which signs in with phone and PIN. All others are for staff. */
    private static final Set<String> PIN_ROLES = Set.of("R01", "R01A", "R07");

    /** The role codes the BRS defines. */
    private static final Set<String> ROLES = Set.of(
            "R01", "R01A", "R02", "R02A", "R03", "R03A", "R04", "R05", "R05A", "R06", "R07", "R08", "R08A", "R09",
            "R10", "R10A", "R11", "R11A", "R12", "R13", "R14", "R15", "R16", "R17", "R18", "R19", "R20", "R21",
            "R22", "R23", "R24", "R25", "R25A", "R26", "R27", "R27A", "R28", "R28A", "R29", "R31", "R32", "DPO",
            "MOLFR_ADM");   // MoLFR Administration, the last approval level (decision D11)

    /** What we remember about one signed-in user for 60 seconds. */
    private static class CachedAccess {
        private final AccessAccount account;   // null when the user has no account
        private final List<DatedGrant> grants;
        private final Instant loaded;

        CachedAccess(AccessAccount account, List<DatedGrant> grants, Instant loaded) {
            this.account = account;
            this.grants = grants;
            this.loaded = loaded;
        }
    }

    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final StaffRepository staffRepository;
    private final Clock clock;
    private final AuditClient audit;
    private final Set<String> forbiddenPairs;
    private final Map<String, CachedAccess> cache = new ConcurrentHashMap<>();

    public AccountService(AccountRepository accountRepository, RoleRepository roleRepository,
                          RefreshTokenRepository refreshTokenRepository, StaffRepository staffRepository,
                          Clock clock, AuditClient audit,
                          @Value("${somlits.auth.forbidden-role-pairs:}") Set<String> forbiddenPairs) {
        this.accountRepository = accountRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.staffRepository = staffRepository;
        this.clock = clock;
        this.audit = audit;
        this.forbiddenPairs = forbiddenPairs;
    }

    // ---------- creating accounts ----------

    @Transactional
    public UUID createPinAccount(UUID personRef, String phone, AccountKind kind) {
        if (kind == AccountKind.STAFF) {
            throw new IllegalArgumentException("Staff sign in through Entra ID");
        }
        UUID id = UUID.randomUUID();
        String number = InputRules.phone(phone);
        accountRepository.lockPhone(number);
        if (staffRepository.phoneExists(number)) {
            throw new AuthException("PHONE_IN_USE", 422, "This phone already has an account");
        }
        try {
            accountRepository.insertPinAccount(id, kind, number, personRef, clock.instant());
        } catch (DuplicateKeyException e) {
            throw new AuthException("ACCOUNT_EXISTS", 422, "This phone already has an account");
        }
        audit.record(AuditEvent.of("ACCOUNT_CREATED").record("ACCOUNT", id).build());
        return id;
    }

    /** Safe to repeat: the same person, phone and kind give back the account made before. */
    @Transactional
    public FoundAccount findOrCreatePinAccount(UUID personRef, String phone, AccountKind kind) {
        String number = InputRules.phone(phone);
        accountRepository.lockPhone(number);
        UUID existing = accountRepository.findPinAccountId(number, personRef, kind);
        if (existing != null) {
            return new FoundAccount(existing, false);
        }
        return new FoundAccount(createPinAccount(personRef, number, kind), true);
    }

    @Transactional
    public UUID linkStaffAccount(UUID personRef, String issuer, String subject) {
        UUID id = UUID.randomUUID();
        try {
            accountRepository.insertStaffAccount(id, issuer, subject, personRef, clock.instant());
        } catch (DuplicateKeyException e) {
            throw new AuthException("ACCOUNT_EXISTS", 422, "This sign-in already has an account");
        }
        audit.record(AuditEvent.of("ACCOUNT_CREATED").record("ACCOUNT", id).build());
        return id;
    }

    // ---------- roles ----------

    @Transactional
    public UUID grantRole(UUID accountId, String roleCode, Scope scope, Instant validTo, UUID grantedBy) {
        return grantRole(accountId, roleCode, scope, validTo, false, grantedBy);
    }

    /** An acting role is temporary cover, so it must say when it ends (FR-UR-95). */
    @Transactional
    public UUID grantRole(UUID accountId, String roleCode, Scope scope, Instant validTo, boolean acting,
                          UUID grantedBy) {
        requireGrantable(roleCode, scope, validTo, acting);
        if (accountId.equals(grantedBy)) {
            throw new AuthException("SELF_GRANT", 422, "Nobody gives a role to themselves");
        }
        // Two parallel grants to one account queue here, so they cannot both pass the pair check.
        String kind = requireOpen(accountId);
        if (!AccountKind.STAFF.name().equals(kind) && !PIN_ROLES.contains(roleCode)) {
            throw new AuthException("ROLE_NOT_ALLOWED", 422, roleCode + " is for staff accounts only");
        }
        requireNoRoleConflict(accountId, roleCode);

        UUID id = UUID.randomUUID();
        roleRepository.insert(id, accountId, roleCode, scope, clock.instant(), validTo, grantedBy, acting);
        audit.record(AuditEvent.of("ROLE_GRANTED").record("ACCOUNT", accountId)
                .change(null, "{\"role\":\"" + roleCode + "\",\"level\":\"" + scope.level() + "\"}").build());
        clearCacheAfterCommit();
        return id;
    }

    /** Accounts that hold the role for this area, for other services. At most 100. */
    public List<UUID> holdersOf(String roleCode, ScopeLevel level, String code) {
        return roleRepository.findHolders(roleCode, level, code, clock.instant());
    }

    /** The rules about the role itself, whoever is to get it. */
    void requireGrantable(String roleCode, Scope scope, Instant validTo, boolean acting) {
        if (acting && validTo == null) {
            throw new AuthException("BAD_VALUE", 422, "An acting role needs an end date");
        }
        if (roleCode == null || !ROLES.contains(roleCode)) {
            throw new AuthException("BAD_VALUE", 422, "Unknown role code");
        }
        InputRules.requireArea(scope);
        if (validTo != null && !validTo.isAfter(clock.instant())) {
            throw new AuthException("BAD_VALUE", 422, "The end date is already past");
        }
    }

    /** Forbidden pairs inside one list of roles, before any account exists. */
    void requireNoConflictAmong(List<String> roleCodes) {
        for (String pair : forbiddenPairs) {
            String[] both = pair.split(":");
            if (both.length == 2 && roleCodes.contains(both[0].trim()) && roleCodes.contains(both[1].trim())) {
                throw new AuthException("ROLE_CONFLICT", 422, "One person may not hold " + pair);
            }
        }
    }

    private void requireNoRoleConflict(UUID accountId, String newRole) {
        for (String held : roleRepository.findActiveRoleCodes(accountId, clock.instant())) {
            if (forbiddenPairs.contains(held + ":" + newRole) || forbiddenPairs.contains(newRole + ":" + held)) {
                throw new AuthException("ROLE_CONFLICT", 422,
                        held + " and " + newRole + " break separation of duties");
            }
        }
    }

    public RoleAssignment assignment(UUID assignmentId) {
        RoleAssignment assignment = roleRepository.findAssignment(assignmentId);
        if (assignment == null) {
            throw new AuthException("NOT_FOUND", 404, "No such role assignment");
        }
        return assignment;
    }

    @Transactional
    public void revokeRole(UUID assignmentId, UUID revokedBy) {
        RoleAssignment assignment = assignment(assignmentId);
        if (!roleRepository.revoke(assignmentId, revokedBy, clock.instant())) {
            throw new AuthException("NOT_FOUND", 404, "No such role assignment");
        }
        audit.record(AuditEvent.of("ROLE_REVOKED").record("ACCOUNT", assignment.getAccountId())
                .change("{\"role\":\"" + assignment.getRoleCode() + "\"}", null).build());
        clearCacheAfterCommit();
    }

    /** The registry gives an owner or keeper their role. Safe to repeat. */
    @Transactional
    public UUID grantRegistryRole(UUID accountId, String roleCode, Scope scope) {
        requirePinAccount(accountId);
        UUID held = roleRepository.findOpenEndedAssignment(accountId, roleCode, scope);
        if (held != null) {
            return held;
        }
        return grantRole(accountId, roleCode, scope, null, false, null);
    }

    public List<Scope> scopesOf(UUID accountId) {
        if (!accountRepository.exists(accountId)) {
            throw new AuthException("NOT_FOUND", 404, "No such account");
        }
        return roleRepository.findScopes(accountId);
    }

    // ---------- account status ----------

    @Transactional
    public void suspend(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        requireOpen(accountId);
        accountRepository.setStatus(accountId, "SUSPENDED");
        refreshTokenRepository.revokeAll(accountId, clock.instant());
        audit.record(AuditEvent.of("ACCOUNT_SUSPENDED").record("ACCOUNT", accountId).reason(reason).build());
        clearCacheAfterCommit();
    }

    @Transactional
    public void unsuspend(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        requireOpen(accountId);
        accountRepository.setStatus(accountId, "ACTIVE");
        audit.record(AuditEvent.of("ACCOUNT_UNSUSPENDED").record("ACCOUNT", accountId).reason(reason).build());
        clearCacheAfterCommit();
    }

    /** For good: the record and its history stay, and nothing opens it again (FR-UR-100, FR-UR-104). */
    @Transactional
    public void close(UUID accountId, String reason, UUID by) {
        requireReason(reason);
        if (accountId.equals(by)) {
            throw new AuthException("SELF_ACTION", 422, "Nobody closes their own account");
        }
        requireOpen(accountId);
        accountRepository.setStatus(accountId, "CLOSED");
        refreshTokenRepository.revokeAll(accountId, clock.instant());
        audit.record(AuditEvent.of("ACCOUNT_CLOSED").record("ACCOUNT", accountId).reason(reason).build());
        clearCacheAfterCommit();
    }

    @Transactional
    public void closePinAccount(UUID accountId, String reason) {
        requirePinAccount(accountId);
        close(accountId, reason, null);
    }

    /** A keeper's access stops at this time; no time means it has no end (FR-UR-54). */
    @Transactional
    public void setEndDate(UUID accountId, Instant validUntil) {
        requirePinAccount(accountId);
        accountRepository.setValidUntil(accountId, validUntil);
        audit.record(AuditEvent.of("ACCOUNT_END_DATE_SET").record("ACCOUNT", accountId).build());
        clearCacheAfterCommit();
    }

    /** Locks the account until the transaction ends and returns its kind. A closed one cannot change. */
    String requireOpen(UUID accountId) {
        AccountStatus account = accountRepository.lockById(accountId);
        if (account == null) {
            throw new AuthException("NOT_FOUND", 404, "No such account");
        }
        if ("CLOSED".equals(account.getStatus())) {
            throw new AuthException("ACCOUNT_CLOSED", 422, "This account is closed");
        }
        return account.getKind();
    }

    private void requirePinAccount(UUID accountId) {
        String kind = requireOpen(accountId);
        if (AccountKind.STAFF.name().equals(kind)) {
            throw new AuthException("NOT_ALLOWED", 422, "This is for owner and keeper accounts only");
        }
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new AuthException("REASON_REQUIRED", 422, "Give a reason");
        }
        if (reason.length() > MAX_REASON) {
            throw new AuthException("BAD_VALUE", 422, "Keep the reason within " + MAX_REASON + " characters");
        }
    }

    // ---------- access checks, with a short cache ----------

    /** As below, but an owner's token also stops working once its session has been ended. */
    @Override
    public Access accessOf(String issuer, String subject, String sessionId) {
        if (sessionId != null && Tokens.ISSUER.equals(issuer) && !refreshTokenRepository.isSessionLive(sessionId)) {
            return Access.NONE;
        }
        return accessOf(issuer, subject);
    }

    @Override
    public Access accessOf(String issuer, String subject) {
        Instant now = clock.instant();
        String key = issuer + "|" + subject;
        CachedAccess cached = cache.get(key);
        if (cached == null || now.isBefore(cached.loaded) || !now.isBefore(cached.loaded.plus(CACHE_TIME))) {
            cached = load(issuer, subject, now);
            // Unknown accounts are not cached: a new one must work at once.
            if (cached.account != null) {
                cache.put(key, cached);
            }
        }
        if (cached.account == null) {
            return new Access(null, false, List.of());
        }
        // End dates are checked on every call, not only when loaded.
        Instant validUntil = cached.account.getValidUntil();
        boolean active = "ACTIVE".equals(cached.account.getStatus())
                && (validUntil == null || now.isBefore(validUntil));
        List<Grant> current = new ArrayList<>();
        for (DatedGrant dated : cached.grants) {
            if (dated.getValidTo() == null || now.isBefore(dated.getValidTo())) {
                current.add(dated.getGrant());
            }
        }
        return new Access(cached.account.getId(), active, current);
    }

    private CachedAccess load(String issuer, String subject, Instant now) {
        AccessAccount account;
        if (Tokens.ISSUER.equals(issuer)) {
            account = accountRepository.findForOwnToken(subject);
        } else {
            account = accountRepository.findForStaffSignIn(issuer, subject);
        }
        if (account == null) {
            return new CachedAccess(null, List.of(), now);
        }
        return new CachedAccess(account, roleRepository.findStartedGrants(account.getId(), now), now);
    }

    /** This copy of the app forgets at once; another copy catches up within 60 seconds. */
    private void clearCacheAfterCommit() {
        // Spring calls afterCommit() once the current transaction has been saved.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache.clear();
            }
        });
    }

    /** For a change already committed outside a Spring transaction annotation. */
    void clearCache() {
        cache.clear();
    }
}
