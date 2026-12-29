package so.molfr.somlits.test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock the tests can move or freeze. */
public class MutableClock extends Clock {
    private Duration offset = Duration.ZERO;
    private Instant fixed;

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public synchronized Instant instant() { return fixed != null ? fixed : Instant.now().plus(offset); }
    public synchronized void advance(Duration d) { offset = offset.plus(d); }
    public synchronized void fix(Instant at) { fixed = at; }
}
