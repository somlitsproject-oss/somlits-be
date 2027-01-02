package so.molfr.somlits.settings.model;

/** A state, region or district. Also the body of POST /v1/org-units. */
public class OrgUnit {
    private String code;
    private String level;
    private String name;
    private String parentCode;
    private boolean active;

    public OrgUnit() {
    }

    public OrgUnit(String code, String level, String name, String parentCode, boolean active) {
        this.code = code;
        this.level = level;
        this.name = name;
        this.parentCode = parentCode;
        this.active = active;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getParentCode() {
        return parentCode;
    }

    public void setParentCode(String parentCode) {
        this.parentCode = parentCode;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
