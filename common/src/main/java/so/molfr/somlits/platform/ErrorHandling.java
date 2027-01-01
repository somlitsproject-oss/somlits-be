package so.molfr.somlits.platform;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import so.molfr.somlits.common.ApiException;

@RestControllerAdvice
class ErrorHandling extends ResponseEntityExceptionHandler {
    private final Problems problems;

    ErrorHandling(Problems problems) { this.problems = problems; }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> refused(ApiException e, HttpServletRequest request) {
        if (e.status() == 403) problems.record(request);
        ResponseEntity.BodyBuilder response = ResponseEntity.status(e.status());
        if (e.retryAfterSeconds() != null) response.header(HttpHeaders.RETRY_AFTER, e.retryAfterSeconds().toString());
        return response.body(Problems.detail(e.status(), e.code(), e.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> denied(AccessDeniedException e, HttpServletRequest request) {
        problems.record(request);
        return ResponseEntity.status(403).body(Problems.detail(403, "FORBIDDEN", "You are not allowed to do this"));
    }
}
