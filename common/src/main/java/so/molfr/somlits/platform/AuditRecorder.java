package so.molfr.somlits.platform;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.audit.AuditSink;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.CallerToken;
import so.molfr.somlits.security.Grant;

/** Fills in who, when and from where, inside the service where it happened. */
@Component
public class AuditRecorder implements AuditClient {
    private static final Set<String> CHANNELS = Set.of("WEB", "TABLET", "FARMER_APP", "SMS", "USSD", "SYSTEM");

    private final AuditSink sink;
    private final Clock clock;

    AuditRecorder(AuditSink sink, Clock clock) {
        this.sink = sink;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(AuditEvent event) {
        sink.save(complete(event));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAlways(AuditEvent event) {
        sink.save(complete(event));
    }

    private AuditEvent complete(AuditEvent e) {
        try {
            PersonalData.refuse(e.oldValue(), e.newValue(), e.reason(), e.recordId(), e.actorLabel());
            PersonalData.refuseInText(e.reason());
        } catch (IllegalArgumentException refused) {
            throw new ApiException("PERSONAL_DATA", 422, refused.getMessage());
        }
        HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
                ? a.getRequest() : null;
        Access access = null;
        Optional<CallerToken> token = Caller.token();
        if (token.isPresent()) access = token.get().access();

        UUID id = e.entryId() != null ? e.entryId() : UUID.randomUUID();
        Instant at = (e.occurredAt() != null ? e.occurredAt() : clock.instant()).truncatedTo(ChronoUnit.MICROS);
        UUID actorId = e.actorId() != null || access == null ? e.actorId() : access.accountId();
        String actor = e.actorLabel();
        if (actor == null) {
            if (actorId != null) actor = actorId.toString();
            else if (request == null) actor = "SYSTEM";
            else actor = "UNKNOWN";
        }
        String role = e.actorRole();
        if (role == null && access != null && !access.grants().isEmpty()) {
            Set<String> roleCodes = new TreeSet<>(); // each once, in order
            for (Grant grant : access.grants()) roleCodes.add(grant.roleCode());
            role = String.join(",", roleCodes);
        }
        String channel = e.channel() != null ? e.channel() : header(request, "X-Channel", "[A-Z_]{3,10}");
        if (channel == null || !CHANNELS.contains(channel)) channel = request == null ? "SYSTEM" : "WEB";
        String device = e.deviceId() != null ? e.deviceId() : header(request, "X-Device-Id", "[A-Za-z0-9-]{1,40}");
        // Left out, not refused: a bad header must not fail the user's request.
        if (device != null && PersonalData.looksLikeNumber(device)) device = null;
        String ip = e.ipAddress() != null || request == null ? e.ipAddress() : request.getRemoteAddr();
        Double lat = e.latitude(), lon = e.longitude();
        String gps = header(request, "X-Gps", "-?\\d{1,2}(\\.\\d+)?,-?\\d{1,3}(\\.\\d+)?");
        if (lat == null && gps != null) {
            lat = Double.valueOf(gps.split(",")[0]);
            lon = Double.valueOf(gps.split(",")[1]);
        }
        String correlation = e.correlationId() != null ? e.correlationId()
                : request != null && request.getAttribute("correlationId") instanceof String c ? c
                : UUID.randomUUID().toString();
        return new AuditEvent(id, at, e.action(), e.outcome(), actorId, actor, role, channel, device, ip, lat, lon,
                e.districtCode(), e.recordType(), e.recordId(), e.oldValue(), e.newValue(), e.reason(), correlation);
    }

    private static String header(HttpServletRequest request, String name, String pattern) {
        String v = request == null ? null : request.getHeader(name);
        return v != null && v.matches(pattern) ? v : null;
    }
}
