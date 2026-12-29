package so.molfr.somlits.audit;

/** Where a completed entry goes: an outbox in most services, the trail itself in the audit service. */
public interface AuditSink {
    void save(AuditEvent complete);
}
