package so.molfr.somlits.approval.client;

import so.molfr.somlits.approval.model.Outcome;

/** Tells the owning service what was decided. Throws when it did not accept. */
public interface OutcomeSender {
    void send(String ownerService, String body);
}
