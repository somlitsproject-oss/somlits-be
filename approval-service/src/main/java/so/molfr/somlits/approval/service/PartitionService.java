package so.molfr.somlits.approval.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import so.molfr.somlits.approval.repository.PartitionRepository;

/** Keeps a year of monthly partitions ready. */
@Service
public class PartitionService {
    private final PartitionRepository repository;
    private final Clock clock;

    public PartitionService(PartitionRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT24H")
    public void ensure() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        repository.ensurePartitions(today.plusMonths(12));
    }
}
