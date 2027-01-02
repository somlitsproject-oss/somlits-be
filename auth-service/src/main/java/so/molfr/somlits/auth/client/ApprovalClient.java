package so.molfr.somlits.auth.client;

import java.util.UUID;
import so.molfr.somlits.auth.model.ApprovalStatus;

/** The approval service, which decides whether a requested account may be created. */
public interface ApprovalClient {
    /** Returns the approval request id. */
    UUID submit(UUID staffRequestId, UUID requesterId, String districtCode);

    void resubmit(UUID approvalId);

    /** Asked before acting on an outcome, so a made-up message changes nothing. */
    ApprovalStatus status(UUID approvalId);
}
