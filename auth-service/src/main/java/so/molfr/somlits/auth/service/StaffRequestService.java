package so.molfr.somlits.auth.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.auth.client.ApprovalClient;
import so.molfr.somlits.auth.client.StaffNumbers;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.auth.model.ApprovalOutcome;
import so.molfr.somlits.auth.model.ApprovalStatus;
import so.molfr.somlits.auth.model.NewRole;
import so.molfr.somlits.auth.model.NewStaff;
import so.molfr.somlits.auth.model.StaffRequest;
import so.molfr.somlits.auth.model.StaffRequestRecord;
import so.molfr.somlits.auth.model.StaffRequestResponse;
import so.molfr.somlits.auth.model.StaffRequestView;
import so.molfr.somlits.auth.repository.StaffRequestRepository;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.ScopeLevel;

/** Accounts a supervisor asks for; they are created only when approval A3 is given (FR-UR-94). */
@Service
public class StaffRequestService {
    private final StaffRequestRepository requests;
    private final UserService userService;
    private final UserPermissions permissions;
    private final StaffAccountService staffAccountService;
    private final StaffNumbers staffNumbers;
    private final ApprovalClient approvals;
    private final AuditClient audit;
    private final ObjectMapper json;
    private final Clock clock;

    public StaffRequestService(StaffRequestRepository requests, UserService userService,
                               UserPermissions permissions, StaffAccountService staffAccountService,
                               StaffNumbers staffNumbers, ApprovalClient approvals, AuditClient audit,
                               ObjectMapper json, Clock clock) {
        this.requests = requests;
        this.userService = userService;
        this.permissions = permissions;
        this.staffAccountService = staffAccountService;
        this.staffNumbers = staffNumbers;
        this.approvals = approvals;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /**
     * Not one transaction on purpose: the row must be saved before the approval service is told,
     * because the outcome can come back at once.
     */
    public StaffRequestResponse create(StaffRequest request) {
        permissions.requireRequester();
        NewStaff staff = userService.checkStaff(request, true);
        staffAccountService.refuseDuplicates(staff);
        UUID id = UUID.randomUUID();
        UUID me = Caller.access().accountId();
        if (!requests.insert(id, me, staff.getSubject(), write(request), clock.instant())) {
            id = requests.takeUnsent(staff.getSubject(), me, write(request), clock.instant());
            if (id == null) {
                throw new AuthException("ALREADY_PENDING", 409, "This sign-in already has an open request");
            }
        }
        // If this fails the row stays: the approval service may have it, and sending again is safe.
        requests.markSent(id, approvals.submit(id, me, district(staff)));
        audit.record(AuditEvent.of("ACCOUNT_REQUESTED").record("STAFF_REQUEST", id).build());
        return new StaffRequestResponse(id, "PENDING");
    }

    public StaffRequestView view(UUID requestId) {
        StaffRequestRecord record = load(requestId);
        if (!record.getRequestedBy().equals(Caller.access().accountId()) && !permissions.mayReadRequest()) {
            throw new AccessDeniedException("You may not see this request");
        }
        return new StaffRequestView(requestId, record.getStatus(), record.getReason(), record.getAccountId(),
                read(record.getDetails()));
    }

    /** Corrects a returned request and sends it round again. */
    public void update(UUID requestId, StaffRequest request) {
        permissions.requireRequester();
        StaffRequestRecord record = load(requestId);
        if (!record.getRequestedBy().equals(Caller.access().accountId())) {
            throw new AccessDeniedException("Only whoever raised the request may correct it");
        }
        NewStaff staff = userService.checkStaff(request, true);
        staffAccountService.refuseDuplicates(staff);
        if (!requests.reopen(requestId, staff.getSubject(), write(request), clock.instant())) {
            throw new AuthException("BAD_STATUS", 409, "Only a returned request can be corrected");
        }
        // If this fails the correction stays: the approval service may have it, and it can be sent again.
        approvals.resubmit(record.getApprovalId());
        requests.markSent(requestId, record.getApprovalId());
        audit.record(AuditEvent.of("ACCOUNT_REQUEST_CORRECTED").record("STAFF_REQUEST", requestId).build());
    }

    /** Safe to receive twice: only the round that is waiting is acted on. */
    @Transactional
    public void apply(ApprovalOutcome outcome) {
        UUID id;
        try {
            id = UUID.fromString(outcome.getSubjectId());
        } catch (RuntimeException e) {
            return;
        }
        StaffRequestRecord record = requests.lock(id);
        if (record == null || !record.getStatus().equals("PENDING") || record.getRound() != outcome.getRound()) {
            return;
        }
        ApprovalStatus decided = confirm(record, outcome);
        if ("APPROVED".equals(outcome.getResult())) {
            createAccount(record, decided.getDecidedBy());
        } else {
            requests.finish(id, outcome.getResult(), null, decided.getReason(), clock.instant());
        }
    }

    /**
     * The internal key is shared, so the message alone proves nothing. The approval id in the message is
     * used only when none was saved, and must then belong to this account request.
     */
    private ApprovalStatus confirm(StaffRequestRecord record, ApprovalOutcome outcome) {
        UUID approvalId = record.getApprovalId();
        if (approvalId == null) {
            approvalId = outcome.getRequestId();
        }
        String result = outcome.getResult();
        boolean known = "APPROVED".equals(result) || "RETURNED".equals(result) || "REJECTED".equals(result);
        if (known && approvalId != null) {
            ApprovalStatus decided = approvals.status(approvalId);
            boolean ours = "A3".equals(decided.getTypeCode())
                    && record.getRequestId().toString().equals(decided.getSubjectId());
            boolean same = decided.getStatus().equals(result)
                    || "APPROVED".equals(result) && "AUTO_APPROVED".equals(decided.getStatus());
            if (ours && same && decided.getRound() == record.getRound()) {
                requests.markSent(record.getRequestId(), approvalId);
                return decided;
            }
        }
        throw new AuthException("NOT_CONFIRMED", 409, "The approval service has not made this decision");
    }

    private void createAccount(StaffRequestRecord record, UUID decidedBy) {
        NewStaff staff = userService.approvedStaff(read(record.getDetails()));
        UUID by = decidedBy;
        if (by == null) {
            by = record.getRequestedBy();
        }
        try {
            userService.requireGrantable(staff);
            staffAccountService.refuseDuplicates(staff);
        } catch (AuthException e) {
            // Trying again cannot help, so the request is closed with the reason.
            requests.finish(record.getRequestId(), "FAILED", null, e.getMessage(), clock.instant());
            return;
        }
        String number = staffNumbers.next("staff-request:" + record.getRequestId(), by.toString());
        UUID accountId = staffAccountService.create(staff, number, by);
        requests.finish(record.getRequestId(), "APPROVED", accountId, null, clock.instant());
    }

    /** The district of the first district role, or null when every role is wider. */
    private static String district(NewStaff staff) {
        for (NewRole role : staff.getRoles()) {
            if (role.getScope().level() == ScopeLevel.DISTRICT) {
                return role.getScope().code();
            }
        }
        return null;
    }

    private StaffRequestRecord load(UUID requestId) {
        StaffRequestRecord record = requests.find(requestId);
        if (record == null) {
            throw new AuthException("NOT_FOUND", 404, "No such request");
        }
        return record;
    }

    private String write(StaffRequest request) {
        try {
            return json.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The request cannot be written", e);
        }
    }

    private StaffRequest read(String details) {
        try {
            return json.readValue(details, StaffRequest.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A stored request cannot be read", e);
        }
    }
}
