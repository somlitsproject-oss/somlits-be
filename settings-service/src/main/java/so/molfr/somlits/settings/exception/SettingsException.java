package so.molfr.somlits.settings.exception;

import so.molfr.somlits.common.ApiException;

/**
 * Every request the settings service refuses.
 * The shared error handler in the common module turns it into the JSON error response.
 */
public class SettingsException extends ApiException {
    public SettingsException(String code, int status, String message) {
        super(code, status, message);
    }
}
