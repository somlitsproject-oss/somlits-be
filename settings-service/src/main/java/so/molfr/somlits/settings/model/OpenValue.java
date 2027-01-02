package so.molfr.somlits.settings.model;

import java.util.UUID;

/** The current row of a setting in one area. */
public class OpenValue {
    private final UUID id;
    private final String value;
    private final int version;

    public OpenValue(UUID id, String value, int version) {
        this.id = id;
        this.value = value;
        this.version = version;
    }

    public UUID getId() {
        return id;
    }

    public String getValue() {
        return value;
    }

    public int getVersion() {
        return version;
    }
}
