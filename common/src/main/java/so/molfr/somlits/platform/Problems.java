package so.molfr.somlits.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;

/** One error format (RFC 9457 with a code), and an audit entry for every refusal. */
@Component
class Problems {
    private final ObjectMapper json;
    private final AuditClient audit;

    Problems(ObjectMapper json, AuditClient audit) {
        this.json = json;
        this.audit = audit;
    }

    static ProblemDetail detail(int status, String code, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatusCode.valueOf(status), detail);
        p.setProperty("code", code);
        return p;
    }

    void write(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        json.writeValue(response.getOutputStream(), detail(status, code, detail));
    }

    void denied(HttpServletRequest request, HttpServletResponse response) throws IOException {
        record(request);
        write(response, 403, "FORBIDDEN", "You are not allowed to do this");
    }

    void record(HttpServletRequest request) {
        // A phone number in the address would make audit refuse the entry, so hide it first.
        String uri = request.getRequestURI().replaceAll("(\\+|%2[Bb])\\d{8,}", "+hidden");
        // The caller chooses the length, and one too long to index would leave the refusal unrecorded.
        String endpoint = request.getMethod() + " " + uri;
        if (endpoint.length() > 500) endpoint = endpoint.substring(0, 500);
        audit.recordAlways(AuditEvent.of("ACCESS_DENIED").outcome(AuditEvent.Outcome.DENIED)
                .record("ENDPOINT", endpoint).build());
    }
}
