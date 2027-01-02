package so.molfr.somlits.settings.model;

/** A code list item to add or change. */
public class ItemRequest {
    private String labelSo;
    private String labelEn;
    private String labelAr;
    private Boolean active;
    private String reason;

    public String getLabelSo() {
        return labelSo;
    }

    public void setLabelSo(String labelSo) {
        this.labelSo = labelSo;
    }

    public String getLabelEn() {
        return labelEn;
    }

    public void setLabelEn(String labelEn) {
        this.labelEn = labelEn;
    }

    public String getLabelAr() {
        return labelAr;
    }

    public void setLabelAr(String labelAr) {
        this.labelAr = labelAr;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
