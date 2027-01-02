package so.molfr.somlits.id.model;

public class IdResponse {
    private final String kind;
    private final String value;

    public IdResponse(String kind, String value) {
        this.kind = kind;
        this.value = value;
    }

    public String getKind() {
        return kind;
    }

    public String getValue() {
        return value;
    }
}
