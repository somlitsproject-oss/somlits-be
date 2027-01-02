package so.molfr.somlits.id.model;

public class ValidateResponse {
    private final String kind;
    private final String value;
    private final boolean valid;

    public ValidateResponse(String kind, String value, boolean valid) {
        this.kind = kind;
        this.value = value;
        this.valid = valid;
    }

    public String getKind() {
        return kind;
    }

    public String getValue() {
        return value;
    }

    public boolean isValid() {
        return valid;
    }
}
