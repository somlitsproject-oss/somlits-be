package so.molfr.somlits.approval.repository;

import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PartitionRepository {
    private final JdbcTemplate jdbc;

    public PartitionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void ensurePartitions(LocalDate upTo) {
        jdbc.queryForObject("SELECT approval.ensure_partitions(?)", Integer.class, upTo);
    }
}
