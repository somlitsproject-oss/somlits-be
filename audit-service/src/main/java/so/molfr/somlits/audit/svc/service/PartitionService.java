package so.molfr.somlits.audit.svc.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import so.molfr.somlits.audit.svc.repository.IntakeRepository;

/** Keeps a year of monthly partitions ready, so nobody has to add them by hand. */
@Service
public class PartitionService {
    private final IntakeRepository repository;
    private final Clock clock;

    public PartitionService(IntakeRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT24H")
    public void ensure() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        repository.ensurePartitions(today.plusMonths(12));
    }
}
