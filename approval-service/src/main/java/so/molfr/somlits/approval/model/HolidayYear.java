package so.molfr.somlits.approval.model;

import java.util.List;

public class HolidayYear {
    private int year;
    private List<Holiday> holidays;

    public HolidayYear() {
    }

    public HolidayYear(int year, List<Holiday> holidays) {
        this.year = year;
        this.holidays = holidays;
    }

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    public List<Holiday> getHolidays() {
        return holidays;
    }

    public void setHolidays(List<Holiday> holidays) {
        this.holidays = holidays;
    }
}
