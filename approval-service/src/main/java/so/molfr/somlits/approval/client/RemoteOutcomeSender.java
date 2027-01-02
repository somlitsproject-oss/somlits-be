package so.molfr.somlits.approval.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import so.molfr.somlits.platform.PlatformConfig;

/** Posts an outcome to the owning service. Addresses come from configuration only, never from a request. */
@Component
class RemoteOutcomeSender implements OutcomeSender {
    private final Environment environment;
    private final String key;

    RemoteOutcomeSender(Environment environment, @Value("${somlits.internal-key}") String key) {
        this.environment = environment;
        this.key = key;
    }

    @Override
    public void send(String ownerService, String body) {
        String url = environment.getProperty("somlits.services." + ownerService);
        if (url == null) {
            throw new IllegalStateException("No address is configured for " + ownerService);
        }
        PlatformConfig.serviceClient(url, key).post().uri("/internal/approval-outcomes")
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
    }
}
