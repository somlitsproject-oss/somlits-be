package so.molfr.somlits.settings.service;

import org.springframework.stereotype.Component;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.RegionStates;
import so.molfr.somlits.security.Scope;

/**
 * Lists and government structure are national data: a regional administrator may not change them.
 * Used by name in the controller: @PreAuthorize("@adminCheck.national()").
 */
@Component("adminCheck")
public class AdminCheck {
    public boolean national() {
        return Caller.has("R21", Scope.NATIONAL, RegionStates.NONE);
    }
}
