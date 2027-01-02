package so.molfr.somlits.sync.util;

import org.springframework.web.client.RestClientResponseException;

public final class Failures {
    private Failures() {
    }

    /** What went wrong with a call, for a log. Never the message: another module's answer may name people. */
    public static String describe(RuntimeException e) {
        if (e instanceof RestClientResponseException response) {
            return "HTTP " + response.getStatusCode().value();
        }
        return e.getClass().getSimpleName();
    }
}
