package so.molfr.somlits.sync.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Makes next year's monthly partitions and drops record contents older than three months. */
@Service
public class MaintenanceService {
    private final JdbcTemplate jdbc;

    public MaintenanceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT24H")
    public void run() {
        // The database refuses anything younger than three months by its own clock, so ask with it.
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        jdbc.queryForObject("SELECT sync.ensure_partitions(?)", Integer.class, today.plusMonths(12));
        jdbc.queryForObject("SELECT sync.drop_old_content(?)", Integer.class, today.minusMonths(3).minusDays(1));
    }
}
