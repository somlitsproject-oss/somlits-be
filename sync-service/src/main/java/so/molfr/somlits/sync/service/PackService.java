package so.molfr.somlits.sync.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import so.molfr.somlits.sync.client.OwnerModules;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.util.Failures;

/** What a tablet needs to work offline. Each owning module says what changed in the tablet's district. */
@Service
public class PackService {
    private static final Logger log = LoggerFactory.getLogger(PackService.class);
    private static final int LIMIT = 500;

    private final OwnerModules owners;

    public PackService(OwnerModules owners) {
        this.owners = owners;
    }

    public JsonNode changes(Device device, String source, String cursor) {
        if (!owners.knows(source)) {
            throw new SyncException("NOT_FOUND", 404, "No such data");
        }
        if (cursor.length() > 200) {
            throw new SyncException("BAD_VALUE", 422, "The cursor is not one that was given out");
        }
        try {
            return owners.changes(source, device.getDistrict(), cursor, LIMIT);
        } catch (RuntimeException e) {
            log.warn("{} could not give its changes: {}", source, Failures.describe(e));
            throw new SyncException("MODULE_UNAVAILABLE", 503, "Try again later");
        }
    }
}
