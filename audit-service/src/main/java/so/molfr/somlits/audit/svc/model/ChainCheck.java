package so.molfr.somlits.audit.svc.model;

import java.time.Instant;

/** The result of one check of the hash chain. */
public class ChainCheck {
    private final Instant checkedAt;
    private final boolean ok;
    private final long checkedThrough;
    private final Long brokenAt;
    private final String problem;

    public ChainCheck(Instant checkedAt, boolean ok, long checkedThrough, Long brokenAt, String problem) {
        this.checkedAt = checkedAt;
        this.ok = ok;
        this.checkedThrough = checkedThrough;
        this.brokenAt = brokenAt;
        this.problem = problem;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }

    public boolean isOk() {
        return ok;
    }

    public long getCheckedThrough() {
        return checkedThrough;
    }

    public Long getBrokenAt() {
        return brokenAt;
    }

    public String getProblem() {
        return problem;
    }
}
