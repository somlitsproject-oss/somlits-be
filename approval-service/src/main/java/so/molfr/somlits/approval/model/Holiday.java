package so.molfr.somlits.approval.model;

import java.time.LocalDate;

public class Holiday {
    private LocalDate day;
    private String name;

    public Holiday() {
    }

    public Holiday(LocalDate day, String name) {
        this.day = day;
        this.name = name;
    }

    public LocalDate getDay() {
        return day;
    }

    public void setDay(LocalDate day) {
        this.day = day;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
