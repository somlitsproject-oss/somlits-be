package so.molfr.somlits.settings.api;

import org.springframework.stereotype.Component;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.RegionStates;
import so.molfr.somlits.security.Scope;

/** Lists and government structure are national data: a regional administrator may not change them. */
@Component("adminCheck")
class AdminCheck {
    public boolean national() {
        return Caller.has("R21", Scope.NATIONAL, RegionStates.NONE);
    }
}
