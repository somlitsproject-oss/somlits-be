package so.molfr.somlits.platform;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** /internal/** is for other services only. Never publish it on the gateway. */
@Component
class InternalKeyFilter extends OncePerRequestFilter {
    static final String HEADER = "X-Internal-Key";

    // shortcut: one shared key; production should use mutual TLS between services.
    private final byte[] key;

    private final Problems problems;

    InternalKeyFilter(@Value("${somlits.internal-key}") String key, Problems problems) {
        this.problems = problems;
        if (key.length() < 32) throw new IllegalStateException("somlits.internal-key needs 32 characters");
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/internal/")
                && !request.getRequestURI().startsWith(request.getContextPath() + "/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        if (given == null || !MessageDigest.isEqual(key, given.getBytes(StandardCharsets.UTF_8))) {
            problems.write(response, 401, "UNAUTHENTICATED", "Missing or wrong internal key");
            return;
        }
        chain.doFilter(request, response);
    }
}
