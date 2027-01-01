package so.molfr.somlits.platform;

import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.security.Access;

class RemoteAccessClientTest {
    @Test
    void anUnreachableAuthServiceIsNotAnEndedSignIn() {
        var remote = new RemoteAccessClient("http://localhost:1", "key", Clock.systemUTC());
        assertSame(Access.UNAVAILABLE, remote.accessOf("issuer", "subject", "session"));
    }
}
