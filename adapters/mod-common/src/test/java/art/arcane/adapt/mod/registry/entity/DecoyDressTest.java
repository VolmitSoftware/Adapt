package art.arcane.adapt.mod.registry.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecoyDressTest {
    @Test
    void coatAndHandsRoundTripThroughTheSyncedText() {
        DecoyDress dress = DecoyDress.NONE.withCoat("minecraft:sand").withHeld(1, "minecraft:bow")
            .withHeld(2, "minecraft:shield");

        DecoyDress back = DecoyDress.decode(dress.encode());

        assertEquals("minecraft:sand", back.coat());
        assertEquals("minecraft:bow", back.mainHand());
        assertEquals("minecraft:shield", back.offHand());
    }

    @Test
    void anUndressedDecoySyncsNothing() {
        assertEquals("", DecoyDress.NONE.encode());
        assertTrue(DecoyDress.decode("").isEmpty());
        assertTrue(DecoyDress.decode(DecoyDress.NONE.withHeld(1, "minecraft:bow").withHeld(1, "").encode()).isEmpty());
    }

    @Test
    void separatorsInIdsCannotShiftTheFields() {
        DecoyDress dress = DecoyDress.decode(new DecoyDress("a;b", "", "c").encode());

        assertEquals("ab", dress.coat());
        assertEquals("c", dress.offHand());
    }
}
