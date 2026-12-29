package so.molfr.somlits.common;

/** A refused request with a stable code; the app turns it into problem-details JSON. */
public class ApiException extends RuntimeException {
    private final String code;
    private final int status;
    private final Long retryAfterSeconds;

    public ApiException(String code, int status, String detail) {
        this(code, status, detail, null);
    }

    public ApiException(String code, int status, String detail, Long retryAfterSeconds) {
        super(detail);
        this.code = code;
        this.status = status;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public String code() { return code; }
    public int status() { return status; }
    public Long retryAfterSeconds() { return retryAfterSeconds; }
}
