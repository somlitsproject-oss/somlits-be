package so.molfr.somlits.sync.model;

import java.time.Instant;

public class Limits {
    private int warnHours;
    private int remindDays;
    private int blockDays;
    private int medicineListDays;
    private int otherListDays;
    private Instant serverTime;

    public Limits() {
    }

    public Limits(int warnHours, int remindDays, int blockDays, int medicineListDays, int otherListDays, Instant serverTime) {
        this.warnHours = warnHours;
        this.remindDays = remindDays;
        this.blockDays = blockDays;
        this.medicineListDays = medicineListDays;
        this.otherListDays = otherListDays;
        this.serverTime = serverTime;
    }

    public int getWarnHours() {
        return warnHours;
    }

    public void setWarnHours(int warnHours) {
        this.warnHours = warnHours;
    }

    public int getRemindDays() {
        return remindDays;
    }

    public void setRemindDays(int remindDays) {
        this.remindDays = remindDays;
    }

    public int getBlockDays() {
        return blockDays;
    }

    public void setBlockDays(int blockDays) {
        this.blockDays = blockDays;
    }

    public int getMedicineListDays() {
        return medicineListDays;
    }

    public void setMedicineListDays(int medicineListDays) {
        this.medicineListDays = medicineListDays;
    }

    public int getOtherListDays() {
        return otherListDays;
    }

    public void setOtherListDays(int otherListDays) {
        this.otherListDays = otherListDays;
    }

    public Instant getServerTime() {
        return serverTime;
    }

    public void setServerTime(Instant serverTime) {
        this.serverTime = serverTime;
    }
}
