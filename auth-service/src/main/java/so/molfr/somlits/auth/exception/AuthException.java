package so.molfr.somlits.auth.exception;

import so.molfr.somlits.common.ApiException;

/**
 * Every request the auth service refuses.
 * The shared error handler in the common module turns it into the JSON error response.
 */
public class AuthException extends ApiException {
    public AuthException(String code, int status, String message) {
        super(code, status, message);
    }

    /** For "try again later" answers. */
    public AuthException(String code, int status, String message, Long retryAfterSeconds) {
        super(code, status, message, retryAfterSeconds);
    }
}
