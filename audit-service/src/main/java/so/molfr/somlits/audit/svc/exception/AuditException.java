package so.molfr.somlits.audit.svc.exception;

import so.molfr.somlits.common.ApiException;

/**
 * Every request the audit service refuses.
 * The shared error handler in the common module turns it into the JSON error response.
 */
public class AuditException extends ApiException {
    public AuditException(String code, int status, String message) {
        super(code, status, message);
    }
}
