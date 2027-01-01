package so.molfr.somlits.audit.svc.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.audit.PersonalData;
import so.molfr.somlits.common.Req;

class ChainHashTest {
    private static final byte[] ZERO = new byte[32];

    private static final byte[] KEY = "a-test-key-of-at-least-32-characters".getBytes();

    private static String hash(String... fields) {
        return HexFormat.of().formatHex(ChainHash.of(KEY, ZERO, Arrays.asList(fields)));
    }

    @Test @Req("NFR-13")
    void sameInputSameHashAndAnyChangeDiffers() {
        assertArrayEquals(ChainHash.of(KEY, ZERO, List.of("a", "b")), ChainHash.of(KEY, ZERO, List.of("a", "b")));
        // without the key nobody can rebuild the chain
        assertFalse(Arrays.equals(ChainHash.of(KEY, ZERO, List.of("a")),
                ChainHash.of("another-key-of-at-least-32-characters".getBytes(), ZERO, List.of("a"))));
        var all = List.of(hash("a", "b"), hash("x", "b"), hash("a", "x"), hash("a", null), hash("a", ""),
                hash("ab", "c"), hash("a", "bc"));
        assertEquals(all.size(), new HashSet<>(all).size());
    }

    @Test @Req("FR-DP-07")
    void refusesPersonalValuesButAllowsFieldNames() {
        assertThrows(IllegalArgumentException.class, () -> PersonalData.refuse("{\"phone\":\"0610000001\"}"));
        assertThrows(IllegalArgumentException.class, () -> PersonalData.refuse("{\"value\":\"+252610000001\"}"));
        assertDoesNotThrow(() -> PersonalData.refuse("{\"changed\":[\"phone\"]}", null));
    }
}
