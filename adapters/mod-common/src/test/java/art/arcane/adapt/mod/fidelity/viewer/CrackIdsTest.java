package art.arcane.adapt.mod.fidelity.viewer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrackIdsTest {
    @Test
    void sameChannelAndKeyGiveTheSameId() {
        assertEquals(CrackIds.id("adapt:pickaxe", "a"), CrackIds.id("adapt:pickaxe", "a"));
    }

    @Test
    void differentKeysGiveDifferentIds() {
        assertNotEquals(CrackIds.id("adapt:pickaxe", "a"), CrackIds.id("adapt:pickaxe", "b"));
    }

    @Test
    void idsStayNegative() {
        for (int index = 0; index < 1000; index++) {
            assertTrue(CrackIds.id("channel" + index, "key" + (index * 7)) < 0);
        }
    }
}
