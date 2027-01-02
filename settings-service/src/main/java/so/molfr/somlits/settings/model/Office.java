package so.molfr.somlits.settings.model;

import java.util.UUID;

public class Office {
    private final UUID officeId;
    private final String name;
    private final String level;
    private final String orgUnitCode;
    private final String contact;
    private final boolean active;

    public Office(UUID officeId,
            String name,
            String level,
            String orgUnitCode,
            String contact,
            boolean active) {
        this.officeId = officeId;
        this.name = name;
        this.level = level;
        this.orgUnitCode = orgUnitCode;
        this.contact = contact;
        this.active = active;
    }

    public UUID getOfficeId() {
        return officeId;
    }

    public String getName() {
        return name;
    }

    public String getLevel() {
        return level;
    }

    public String getOrgUnitCode() {
        return orgUnitCode;
    }

    public String getContact() {
        return contact;
    }

    public boolean isActive() {
        return active;
    }
}
