package so.molfr.somlits.approval.model;

public class ApprovalType {
    private String typeCode;
    private String name;
    private String ownerService;
    private int targetDays;
    private boolean sameDay;
    private int reminderDays;
    private boolean canSwitchOff;

    public ApprovalType() {
    }

    public ApprovalType(String typeCode, String name, String ownerService, int targetDays, boolean sameDay, int reminderDays, boolean canSwitchOff) {
        this.typeCode = typeCode;
        this.name = name;
        this.ownerService = ownerService;
        this.targetDays = targetDays;
        this.sameDay = sameDay;
        this.reminderDays = reminderDays;
        this.canSwitchOff = canSwitchOff;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getOwnerService() {
        return ownerService;
    }

    public void setOwnerService(String ownerService) {
        this.ownerService = ownerService;
    }

    public int getTargetDays() {
        return targetDays;
    }

    public void setTargetDays(int targetDays) {
        this.targetDays = targetDays;
    }

    public boolean isSameDay() {
        return sameDay;
    }

    public void setSameDay(boolean sameDay) {
        this.sameDay = sameDay;
    }

    public int getReminderDays() {
        return reminderDays;
    }

    public void setReminderDays(int reminderDays) {
        this.reminderDays = reminderDays;
    }

    public boolean isCanSwitchOff() {
        return canSwitchOff;
    }

    public void setCanSwitchOff(boolean canSwitchOff) {
        this.canSwitchOff = canSwitchOff;
    }
}
