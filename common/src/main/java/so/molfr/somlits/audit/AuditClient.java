package so.molfr.somlits.audit;

public interface AuditClient {
    /** Joins the caller's transaction: if the change rolls back, so does the entry. */
    void record(AuditEvent event);

    /** Own transaction, for DENIED and FAILED entries that must survive a rollback. */
    void recordAlways(AuditEvent event);
}
