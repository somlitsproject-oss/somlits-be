package so.molfr.somlits.auth.infra;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.auth.app.StaffNumbers;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.platform.PlatformConfig;

@Component
class RemoteStaffNumbers implements StaffNumbers {
    private final RestClient ids;

    RemoteStaffNumbers(@Value("${somlits.services.id}") String url, @Value("${somlits.internal-key}") String key) {
        this.ids = PlatformConfig.serviceClient(url, key);
    }

    @Override
    public String next(String requestKey, String issuedBy) {
        try {
            return (String) ids.post().uri("/internal/ids").header("Idempotency-Key", requestKey)
                    .body(Map.of("kind", "STAFF", "issuedBy", issuedBy))
                    .retrieve().body(Map.class).get("value");
        } catch (RestClientException e) {
            throw new ApiException("ID_SERVICE_UNAVAILABLE", 503, "No staff number could be issued; try again");
        }
    }
}
