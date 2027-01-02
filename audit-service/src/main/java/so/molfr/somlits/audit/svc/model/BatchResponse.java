package so.molfr.somlits.audit.svc.model;

import java.util.List;
import java.util.UUID;

/** The entries of a batch that were not taken. */
public class BatchResponse {
    private final List<UUID> refused;

    public BatchResponse(List<UUID> refused) {
        this.refused = refused;
    }

    public List<UUID> getRefused() {
        return refused;
    }
}
