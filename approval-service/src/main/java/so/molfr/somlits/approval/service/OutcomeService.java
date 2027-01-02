package so.molfr.somlits.approval.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import so.molfr.somlits.approval.client.OutcomeSender;
import so.molfr.somlits.approval.model.ApprovalRecord;
import so.molfr.somlits.approval.model.DecisionRecord;
import so.molfr.somlits.approval.model.OutboxMessage;
import so.molfr.somlits.approval.model.Outcome;
import so.molfr.somlits.approval.repository.OutboxRepository;

/** Queues each decision with the change that made it, then delivers until the owner accepts. */
@Service
public class OutcomeService {
    private static final Logger log = LoggerFactory.getLogger(OutcomeService.class);
    private static final int BATCH = 100;
    private static final long LONGEST_WAIT_SECONDS = 300;

    private final OutboxRepository outbox;
    private final OutcomeSender sender;
    private final ObjectMapper json;
    private final Clock clock;

    public OutcomeService(OutboxRepository outbox, OutcomeSender sender, ObjectMapper json, Clock clock) {
        this.outbox = outbox;
        this.sender = sender;
        this.json = json;
        this.clock = clock;
    }

    public void queue(ApprovalRecord record, DecisionRecord decision, String ownerService) {
        Outcome outcome = new Outcome(record.getRequestId(), record.getTypeCode(), record.getSubjectType(),
                record.getSubjectId(), decision.getRound(), decision.getChoice(), decision.getResult(),
                decision.getReason(), decision.getDecidedBy(), decision.getDecidedAt());
        try {
            outbox.add(record.getRequestId(), ownerService, json.writeValueAsString(outcome), clock.instant());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The outcome cannot be written", e);
        }
    }

    @Scheduled(initialDelayString = "${somlits.approval.job-delay:PT5S}",
            fixedDelayString = "${somlits.approval.job-delay:PT5S}")
    public void deliver() {
        List<OutboxMessage> batch;
        do {
            Instant now = clock.instant();
            batch = outbox.claim(now, now.plusSeconds(60), BATCH);
            for (OutboxMessage message : batch) {
                send(message);
            }
        } while (batch.size() == BATCH);
    }

    private void send(OutboxMessage message) {
        try {
            sender.send(message.getOwnerService(), message.getBody());
            outbox.delete(message.getId());
        } catch (RuntimeException e) {
            int attempts = message.getAttempts() + 1;
            long wait = Math.min(LONGEST_WAIT_SECONDS, 1L << Math.min(attempts, 20));
            outbox.retryAt(message.getId(), attempts, clock.instant().plus(Duration.ofSeconds(wait)));
            log.warn("Outcome not accepted by {} after {} tries: {}", message.getOwnerService(), attempts,
                    e.getMessage());
        }
    }
}
