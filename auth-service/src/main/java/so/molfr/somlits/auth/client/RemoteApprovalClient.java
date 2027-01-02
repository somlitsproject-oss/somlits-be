package so.molfr.somlits.auth.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import so.molfr.somlits.auth.model.ApprovalStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.auth.exception.AuthException;
import so.molfr.somlits.platform.PlatformConfig;

@Component
class RemoteApprovalClient implements ApprovalClient {
    private final RestClient approvals;

    RemoteApprovalClient(@Value("${somlits.services.approval}") String url,
                         @Value("${somlits.internal-key}") String key) {
        this.approvals = PlatformConfig.serviceClient(url, key);
    }

    @Override
    public UUID submit(UUID staffRequestId, UUID requesterId, String districtCode) {
        Map<String, Object> request = new HashMap<>();
        request.put("requestKey", "staff-request:" + staffRequestId);
        request.put("typeCode", "A3");
        request.put("requesterId", requesterId);
        request.put("subjectType", "STAFF_REQUEST");
        request.put("subjectId", staffRequestId.toString());
        request.put("districtCode", districtCode);
        List<Object> requests = new ArrayList<>();
        requests.add(request);
        Map<?, ?> result;
        try {
            Map<?, ?> body = approvals.post().uri("/internal/approvals").body(Map.of("requests", requests))
                    .retrieve().body(Map.class);
            result = (Map<?, ?>) ((List<?>) body.get("results")).get(0);
        } catch (RestClientException e) {
            throw unavailable();
        }
        String id = (String) result.get("requestId");
        if (id == null) {
            throw unavailable();
        }
        return UUID.fromString(id);
    }

    @Override
    public void resubmit(UUID approvalId) {
        try {
            approvals.post().uri("/internal/approvals/{id}/resubmit", approvalId).body(Map.of())
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.Conflict e) {
            // An earlier try arrived but its answer was lost: it is already waiting, which is what was wanted.
            if (!e.getResponseBodyAsString().contains("ALREADY_PENDING")) {
                throw unavailable();
            }
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    @Override
    public ApprovalStatus status(UUID approvalId) {
        Map<?, ?> body;
        try {
            body = approvals.get().uri("/internal/approvals/{id}", approvalId).retrieve().body(Map.class);
        } catch (RestClientException e) {
            throw unavailable();
        }
        UUID decidedBy = null;
        if (body.get("decidedBy") != null) {
            decidedBy = UUID.fromString((String) body.get("decidedBy"));
        }
        return new ApprovalStatus((String) body.get("typeCode"), (String) body.get("subjectId"),
                (String) body.get("status"), (Integer) body.get("round"),
                (String) body.get("reason"), decidedBy);
    }

    private static AuthException unavailable() {
        return new AuthException("APPROVAL_SERVICE_UNAVAILABLE", 503, "The request was not sent; try again");
    }
}
