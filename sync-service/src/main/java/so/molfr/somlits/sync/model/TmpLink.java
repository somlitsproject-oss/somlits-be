package so.molfr.somlits.sync.model;

public class TmpLink {
    private String tempNumber;
    private String permanentNumber;

    public TmpLink() {
    }

    public TmpLink(String tempNumber, String permanentNumber) {
        this.tempNumber = tempNumber;
        this.permanentNumber = permanentNumber;
    }

    public String getTempNumber() {
        return tempNumber;
    }

    public void setTempNumber(String tempNumber) {
        this.tempNumber = tempNumber;
    }

    public String getPermanentNumber() {
        return permanentNumber;
    }

    public void setPermanentNumber(String permanentNumber) {
        this.permanentNumber = permanentNumber;
    }
}
