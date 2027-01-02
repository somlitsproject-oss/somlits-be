package so.molfr.somlits.auth.util;

import java.sql.Timestamp;
import java.time.Instant;

/** Changes between Java times and database times, keeping null as null. */
public final class DbTime {
    private DbTime() {
    }

    public static Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }

    public static Instant toInstant(Object timestamp) {
        if (timestamp == null) {
            return null;
        }
        return ((Timestamp) timestamp).toInstant();
    }
}
