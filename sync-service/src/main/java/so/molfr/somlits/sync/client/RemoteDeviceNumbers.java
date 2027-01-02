package so.molfr.somlits.sync.client;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.platform.PlatformConfig;
import so.molfr.somlits.sync.exception.SyncException;

@Component
class RemoteDeviceNumbers implements DeviceNumbers {
    private final RestClient ids;

    RemoteDeviceNumbers(@Value("${somlits.services.id}") String url, @Value("${somlits.internal-key}") String key) {
        this.ids = PlatformConfig.serviceClient(url, key);
    }

    @Override
    public String next(String requestKey, String issuedBy) {
        try {
            return (String) ids.post().uri("/internal/ids").header("Idempotency-Key", requestKey)
                    .body(Map.of("kind", "TABLET", "issuedBy", issuedBy))
                    .retrieve().body(Map.class).get("value");
        } catch (RestClientException e) {
            throw new SyncException("ID_SERVICE_UNAVAILABLE", 503, "No tablet number could be issued; try again");
        }
    }
}
