package so.molfr.somlits.audit.svc.model;

import java.util.List;

public class ChainStatus {
    private final long lastSealed;
    private final ChainCheck lastCheck;
    private final List<String> warnings;

    public ChainStatus(long lastSealed, ChainCheck lastCheck, List<String> warnings) {
        this.lastSealed = lastSealed;
        this.lastCheck = lastCheck;
        this.warnings = warnings;
    }

    public long getLastSealed() {
        return lastSealed;
    }

    public ChainCheck getLastCheck() {
        return lastCheck;
    }

    public List<String> getWarnings() {
        return warnings;
    }
}
