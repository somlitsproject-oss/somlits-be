package so.molfr.somlits.audit.svc.app;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps a year of monthly partitions ready, so nobody has to add them by hand. */
@Component
class Partitions {
    private final JdbcClient db;
    private final Clock clock;

    Partitions(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT24H")
    void ensure() {
        db.sql("SELECT audit.ensure_partitions(?)").param(LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusMonths(12))
                .query(Integer.class).single();
    }
}
