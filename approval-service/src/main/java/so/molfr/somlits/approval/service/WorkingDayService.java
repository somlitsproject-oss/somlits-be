package so.molfr.somlits.approval.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Service;
import so.molfr.somlits.approval.repository.HolidayRepository;

/**
 * Due dates in working days: Saturday to Thursday except public holidays (decision D13). A request is due when the office
 * closes on the last day.
 */
@Service
public class WorkingDayService {
    private static final ZoneId MOGADISHU = ZoneId.of("Africa/Mogadishu");
    /** The BRS gives no office hours. */
    private static final LocalTime OFFICE_CLOSES = LocalTime.of(17, 0);

    private final HolidayRepository holidays;

    public WorkingDayService(HolidayRepository holidays) {
        this.holidays = holidays;
    }

    /** With no days, the end of today, or of the next working day when the office has closed. */
    public Instant dueAt(Instant from, int days) {
        ZonedDateTime start = from.atZone(MOGADISHU);
        LocalDate day = start.toLocalDate();
        if (days == 0 && isWorkingDay(day) && start.toLocalTime().isBefore(OFFICE_CLOSES)) {
            return closingTime(day);
        }
        int left = Math.max(days, 1);
        while (left > 0) {
            day = day.plusDays(1);
            if (isWorkingDay(day)) {
                left--;
            }
        }
        return closingTime(day);
    }

    /** The close of the working day that is the given number of working days before the due date. */
    public Instant remindAt(Instant dueAt, int daysBefore) {
        LocalDate day = dueAt.atZone(MOGADISHU).toLocalDate();
        int left = daysBefore;
        while (left > 0) {
            day = day.minusDays(1);
            if (isWorkingDay(day)) {
                left--;
            }
        }
        return closingTime(day);
    }

    private boolean isWorkingDay(LocalDate day) {
        return day.getDayOfWeek() != DayOfWeek.FRIDAY && !holidays.isHoliday(day);
    }

    private static Instant closingTime(LocalDate day) {
        return day.atTime(OFFICE_CLOSES).atZone(MOGADISHU).toInstant();
    }
}
