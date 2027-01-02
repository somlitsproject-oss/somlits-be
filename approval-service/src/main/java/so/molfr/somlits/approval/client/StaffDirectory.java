package so.molfr.somlits.approval.client;

import java.util.List;
import java.util.UUID;

/** Who holds a role in an area, asked of the auth service. */
public interface StaffDirectory {
    List<UUID> holders(String roleCode, String scopeLevel, String scopeCode);
}
