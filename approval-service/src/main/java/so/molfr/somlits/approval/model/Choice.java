package so.molfr.somlits.approval.model;

public class Choice {
    private String choiceCode;
    private String result;
    private boolean reasonRequired;

    public Choice() {
    }

    public Choice(String choiceCode, String result, boolean reasonRequired) {
        this.choiceCode = choiceCode;
        this.result = result;
        this.reasonRequired = reasonRequired;
    }

    public String getChoiceCode() {
        return choiceCode;
    }

    public void setChoiceCode(String choiceCode) {
        this.choiceCode = choiceCode;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }

    public boolean isReasonRequired() {
        return reasonRequired;
    }

    public void setReasonRequired(boolean reasonRequired) {
        this.reasonRequired = reasonRequired;
    }
}
