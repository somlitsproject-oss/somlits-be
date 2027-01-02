package so.molfr.somlits.approval.util;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * Time-ordered request ids (UUID version 7). The creation time is inside the id, so a lookup by id
 * touches only that month's partition.
 */
public final class RequestIds {
    private static final SecureRandom RANDOM = new SecureRandom();

    private RequestIds() {
    }

    /** The time must be whole milliseconds, so that it reads back exactly. */
    public static UUID create(Instant createdAt) {
        long high = (createdAt.toEpochMilli() << 16) | 0x7000L | RANDOM.nextInt(0x1000);
        long low = 0x8000000000000000L | (RANDOM.nextLong() & 0x3FFFFFFFFFFFFFFFL);
        return new UUID(high, low);
    }

    /** Null when this is not one of our ids. */
    public static Instant timeOf(UUID id) {
        if (id.version() != 7) {
            return null;
        }
        return Instant.ofEpochMilli(id.getMostSignificantBits() >>> 16);
    }
}
