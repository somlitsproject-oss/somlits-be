package so.molfr.somlits.approval.exception;

import so.molfr.somlits.common.ApiException;

/**
 * Every request the approval service refuses.
 * The shared error handler in the common module turns it into the JSON error response.
 */
public class ApprovalException extends ApiException {
    public ApprovalException(String code, int status, String message) {
        super(code, status, message);
    }
}
