package so.molfr.somlits.id.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import so.molfr.somlits.common.Req;
import so.molfr.somlits.id.util.CheckDigit;

class IdKindTest {
    @Test @Req("FR-UR-11")
    void formatsMatchThePrdExamples() {
        assertEquals("SO-07-0000001-1", IdKind.OWNER.format(IdScope.region("07"), 2027, 1));
        assertEquals("SO-07-0000002-9", IdKind.OWNER.format(IdScope.region("07"), 2027, 2));
        assertEquals("0703000018", IdKind.PIN.format(new IdScope("07", "03", null), 2027, 1));
        assertEquals(9, CheckDigit.of("070045128"));
    }

    @Test @Req("FR-UR-16")
    void staffNumbersMatchTheBrsExample() {
        IdKind staff = IdKind.valueOf("STAFF");
        assertEquals("STF-000210", staff.format(IdScope.none(), 2027, 210));
        assertTrue(staff.isValid("STF-000210"));
        assertFalse(staff.isValid("STF-210"));
    }

    @Test @Req({"FR-UR-12", "FR-UR-19"})
    void checksNumbers() {
        assertTrue(IdKind.OWNER.isValid("SO-07-0045128-9"));
        assertFalse(IdKind.OWNER.isValid("SO-07-0045218-9"));
        assertFalse(IdKind.OWNER.isValid("SO-07-045128-9"));
        assertTrue(IdKind.PIN.isValid("0703004127"));
        assertFalse(IdKind.PIN.isValid("0703004126"));
        assertTrue(IdKind.KEEPER.isValid("KP-07-0003105-7"));
        assertTrue(IdKind.ANIMAL.isValid("706000000000001"));
        assertTrue(IdKind.TMP.isValid("TMP-TAB-0731-000001"));
    }

    @Test
    void everyIssuableKindAcceptsItsOwnNumbers() {
        IdScope scope = new IdScope("07", "03", "SA");
        for (IdKind kind : IdKind.values()) {
            if (kind.isIssuable()) assertTrue(kind.isValid(kind.format(scope, 2027, 42)), kind.name());
        }
    }
}
