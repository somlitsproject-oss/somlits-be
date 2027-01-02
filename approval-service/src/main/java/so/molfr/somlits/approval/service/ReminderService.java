package so.molfr.somlits.approval.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import so.molfr.somlits.approval.client.NoticeClient;
import so.molfr.somlits.approval.model.Assignment;
import so.molfr.somlits.approval.repository.AssignmentRepository;
import so.molfr.somlits.approval.repository.RequestRepository;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;

/** Reminds approvers before the target time and tells the backups when their turn comes. */
@Service
public class ReminderService {
    private static final int BATCH = 500;

    private final AssignmentRepository assignments;
    private final RequestRepository requests;
    private final NoticeClient notices;
    private final AuditClient audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public ReminderService(AssignmentRepository assignments, RequestRepository requests, NoticeClient notices,
                           AuditClient audit, PlatformTransactionManager transactions, Clock clock) {
        this.assignments = assignments;
        this.requests = requests;
        this.notices = notices;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${somlits.approval.job-delay:PT1M}",
            fixedDelayString = "${somlits.approval.job-delay:PT1M}")
    public void run() {
        int sent;
        do {
            sent = transaction.execute(status -> send("REMINDER", assignments.claimReminders(clock.instant(), BATCH)));
        } while (sent == BATCH);
        do {
            sent = transaction.execute(
                    status -> send("ESCALATION", assignments.claimEscalations(clock.instant(), BATCH)));
        } while (sent == BATCH);
    }

    private int send(String kind, List<Assignment> batch) {
        Instant now = clock.instant();
        for (Assignment assignment : batch) {
            notices.send(kind, assignment.getRequestId(), assignment.getRoleCode(), assignment.getScopeCode(),
                    assignment.getAccountId());
            requests.addHistory(assignment.getRequestId(), now, kind, null, assignment.getTier());
            if (kind.equals("ESCALATION")) {
                audit.record(AuditEvent.of("APPROVAL_ESCALATED").record("APPROVAL", assignment.getRequestId()).build());
            }
        }
        return batch.size();
    }
}
