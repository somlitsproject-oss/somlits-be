package so.molfr.somlits.sync.exception;

import so.molfr.somlits.common.ApiException;

/** Every request the sync service refuses. */
public class SyncException extends ApiException {
    public SyncException(String code, int status, String message) {
        super(code, status, message);
    }
}
