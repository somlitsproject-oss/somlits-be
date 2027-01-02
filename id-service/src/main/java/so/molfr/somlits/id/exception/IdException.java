package so.molfr.somlits.id.exception;

import so.molfr.somlits.common.ApiException;

/**
 * Every request the ID service refuses.
 * The shared error handler in the common module turns it into the JSON error response.
 */
public class IdException extends ApiException {
    public IdException(String code, int status, String message) {
        super(code, status, message);
    }
}
