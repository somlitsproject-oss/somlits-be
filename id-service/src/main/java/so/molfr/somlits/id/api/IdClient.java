package so.molfr.somlits.id.api;

import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdScope;

/** The only door other modules use. */
public interface IdClient {
    /** Use a requestKey that names the business record, e.g. "registration:approval-8812". */
    String issue(IdKind kind, IdScope scope, String requestKey, String issuedBy);

    boolean isValid(IdKind kind, String value);
}
