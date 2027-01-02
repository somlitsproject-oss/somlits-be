package so.molfr.somlits.approval.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import so.molfr.somlits.approval.exception.ApprovalException;
import so.molfr.somlits.platform.PlatformConfig;

@Component
class RemoteStaffDirectory implements StaffDirectory {
    private final RestClient auth;

    RemoteStaffDirectory(@Value("${somlits.services.auth}") String url, @Value("${somlits.internal-key}") String key) {
        this.auth = PlatformConfig.serviceClient(url, key);
    }

    @Override
    public List<UUID> holders(String roleCode, String scopeLevel, String scopeCode) {
        Map<?, ?> body;
        try {
            body = auth.get().uri("/internal/role-holders?role={role}&level={level}&code={code}",
                    roleCode, scopeLevel, scopeCode).retrieve().body(Map.class);
        } catch (RestClientException e) {
            throw new ApprovalException("AUTH_SERVICE_UNAVAILABLE", 503, "Role holders cannot be read; try again");
        }
        List<UUID> accounts = new ArrayList<>();
        for (Object account : (List<?>) body.get("accounts")) {
            accounts.add(UUID.fromString((String) account));
        }
        return accounts;
    }
}
