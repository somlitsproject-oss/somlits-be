package so.molfr.somlits.id.model;

/** A number already saved in the database. */
public class IssuedId {
    private final String value;
    private final IdKind kind;
    private final String requestScope;

    public IssuedId(String value, IdKind kind, String requestScope) {
        this.value = value;
        this.kind = kind;
        this.requestScope = requestScope;
    }

    public String getValue() {
        return value;
    }

    public IdKind getKind() {
        return kind;
    }

    public String getRequestScope() {
        return requestScope;
    }
}
