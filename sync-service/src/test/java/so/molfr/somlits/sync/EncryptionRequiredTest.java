package so.molfr.somlits.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import so.molfr.somlits.common.Req;

@TestPropertySource(properties = "somlits.sync.require-encryption=true")
class EncryptionRequiredTest extends SyncTestBase {
    @Test
    @Req("US-SYN-01")
    void aPlainBatchIsRefused() throws Exception {
        Tablet tablet = activeTablet(officer);
        assertEquals("NOT_ENCRYPTED", upload(tablet, record(UUID.randomUUID(), "registry.owner")).code());
        assertEquals(0, count("SELECT count(*) FROM sync.receipt"));
    }
}
