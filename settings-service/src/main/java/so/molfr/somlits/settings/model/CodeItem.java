package so.molfr.somlits.settings.model;

/** One entry of a code list. */
public class CodeItem {
    private final String code;
    private final String labelSo;
    private final String labelEn;
    private final String labelAr;
    private final boolean active;
    private final long revision;

    public CodeItem(String code,
            String labelSo,
            String labelEn,
            String labelAr,
            boolean active,
            long revision) {
        this.code = code;
        this.labelSo = labelSo;
        this.labelEn = labelEn;
        this.labelAr = labelAr;
        this.active = active;
        this.revision = revision;
    }

    public String getCode() {
        return code;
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

    public long getRevision() {
        return revision;
    }
}
