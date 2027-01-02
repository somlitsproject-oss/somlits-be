package so.molfr.somlits.sync.client;

import com.fasterxml.jackson.databind.JsonNode;
import so.molfr.somlits.sync.model.Delivery;
import so.molfr.somlits.sync.model.OwnerAnswer;

/** The modules that own the records: registry, animal, health and the rest. */
public interface OwnerModules {
    boolean knows(String source);

    /** Must be harmless to repeat. Throws when the module cannot be reached. */
    OwnerAnswer deliver(String source, Delivery delivery);

    JsonNode changes(String source, String district, String cursor, int limit);
}
