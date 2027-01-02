package so.molfr.somlits.approval.client;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** shortcut: logs the notice; send it through notification-service once that exists. */
@Component
class LogNoticeClient implements NoticeClient {
    private static final Logger log = LoggerFactory.getLogger(LogNoticeClient.class);

    @Override
    public void send(String kind, UUID requestId, String roleCode, String scopeCode, UUID accountId) {
        log.info("{} for request {} to {} {}: not sent, there is no notification service yet",
                kind, requestId, roleCode, scopeCode);
    }
}
