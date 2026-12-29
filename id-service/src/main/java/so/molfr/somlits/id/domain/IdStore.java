package so.molfr.somlits.id.domain;

import java.util.Optional;

public interface IdStore {
    record Issued(String value, IdKind kind, String requestScope) {}

    Optional<Issued> findByKey(String requestKey);

    long next(IdKind kind, String counterScope);

    /** False when the request key is already taken. */
    boolean save(Issued issued, String counterScope, long seq, String requestKey, String issuedBy);
}
