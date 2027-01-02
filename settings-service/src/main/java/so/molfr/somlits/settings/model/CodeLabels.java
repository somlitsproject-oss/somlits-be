package so.molfr.somlits.settings.model;

/** The part of a code item that the audit trail records. */
public class CodeLabels {
    private final String labelSo;
    private final String labelEn;
    private final String labelAr;
    private final boolean active;

    public CodeLabels(String labelSo, String labelEn, String labelAr, boolean active) {
        this.labelSo = labelSo;
        this.labelEn = labelEn;
        this.labelAr = labelAr;
        this.active = active;
    }

    public String getLabelSo() {
        return labelSo;
    }

    public String getLabelEn() {
        return labelEn;
    }

    public String getLabelAr() {
        return labelAr;
    }

    public boolean isActive() {
        return active;
    }
}
