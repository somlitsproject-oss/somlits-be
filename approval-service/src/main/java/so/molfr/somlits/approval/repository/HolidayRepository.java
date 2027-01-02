package so.molfr.somlits.approval.repository;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import so.molfr.somlits.approval.model.Holiday;

@Repository
public class HolidayRepository {
    private final JdbcTemplate jdbc;

    public HolidayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isHoliday(LocalDate day) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM approval.holiday WHERE day = ?", Integer.class, day);
        return count != null && count > 0;
    }

    public List<Holiday> find(int year) {
        return jdbc.query("SELECT * FROM approval.holiday WHERE day >= ? AND day < ? ORDER BY day",
                (row, number) -> new Holiday(row.getObject("day", LocalDate.class), row.getString("name")),
                LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1));
    }

    public void deleteYear(int year) {
        jdbc.update("DELETE FROM approval.holiday WHERE day >= ? AND day < ?",
                LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1));
    }

    public void insert(Holiday holiday) {
        jdbc.update("INSERT INTO approval.holiday VALUES (?, ?) ON CONFLICT DO NOTHING",
                holiday.getDay(), holiday.getName());
    }
}
