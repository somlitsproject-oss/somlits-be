package so.molfr.somlits.approval.client;

import java.util.UUID;

/** Reminders and escalations. Real messages wait for notification-service. */
public interface NoticeClient {
    void send(String kind, UUID requestId, String roleCode, String scopeCode, UUID accountId);
}
