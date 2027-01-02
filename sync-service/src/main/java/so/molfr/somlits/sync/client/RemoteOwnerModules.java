package so.molfr.somlits.sync.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import so.molfr.somlits.platform.PlatformConfig;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;

/** The owning modules listed under somlits.sync.owners, one address for each record source. */
@Component
class RemoteOwnerModules implements OwnerModules {
    private final Map<String, RestClient> owners = new HashMap<>();

    RemoteOwnerModules(Environment environment) {
        Map<String, String> addresses = Binder.get(environment)
                .bind("somlits.sync.owners", Bindable.mapOf(String.class, String.class))
                .orElse(new HashMap<>());
        String key = environment.getRequiredProperty("somlits.internal-key");
        for (Map.Entry<String, String> address : addresses.entrySet()) {
            owners.put(address.getKey(), PlatformConfig.serviceClient(address.getValue(), key));
        }
    }

    @Override
    public boolean knows(String source) {
        return owners.containsKey(source);
    }

    @Override
    public OwnerAnswer deliver(String source, Delivery delivery) {
        return owners.get(source).post().uri("/internal/sync-records").body(delivery)
                .retrieve().body(OwnerAnswer.class);
    }

    @Override
    public JsonNode changes(String source, String district, String cursor, int limit) {
        return owners.get(source).get()
                .uri("/internal/area-changes?district={district}&cursor={cursor}&limit={limit}",
                        district, cursor, limit)
                .retrieve().body(JsonNode.class);
    }
}
