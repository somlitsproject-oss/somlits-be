package so.molfr.somlits.approval.util;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import so.molfr.somlits.approval.exception.ApprovalException;

/** Where the last page ended: a time and an id, which together are unique. */
public class Cursor {
    private final Instant time;
    private final UUID id;

    public Cursor(Instant time, UUID id) {
        this.time = time;
        this.id = id;
    }

    public Instant getTime() {
        return time;
    }

    public UUID getId() {
        return id;
    }

    /** Null for the first page. */
    public static Cursor read(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.split("_");
        try {
            Instant time = Instant.EPOCH.plus(Long.parseLong(parts[0]), ChronoUnit.MICROS);
            return new Cursor(time, UUID.fromString(parts[1]));
        } catch (RuntimeException e) {
            throw new ApprovalException("BAD_VALUE", 422, "The cursor is not valid");
        }
    }

    public static String write(Instant time, UUID id) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, time) + "_" + id;
    }
}
