package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecoyMathTest {
    @Test
    void zombieReachesAPlayerSizedDecoyFromAboutTwoBlocks() {
        assertEquals(Math.sqrt((1.2D * 1.2D) + 0.6D) + 0.3D, DecoyMath.meleeReach(0.6D, 0.6D), 1.0E-9D);
    }

    @Test
    void aMobStrikesOncePerCooldown() {
        assertTrue(DecoyMath.mayStrike(5, null));
        assertFalse(DecoyMath.mayStrike(24, 5));
        assertTrue(DecoyMath.mayStrike(25, 5));
    }

    @Test
    void zeroHitsToBreakNeverBreaks() {
        assertFalse(DecoyMath.breaks(100, 0));
        assertFalse(DecoyMath.breaks(2, 3));
        assertTrue(DecoyMath.breaks(3, 3));
    }

    @Test
    void extendedLifeRunsLonger() {
        assertFalse(DecoyMath.expired(100, 0, 0));
        assertTrue(DecoyMath.expired(100, 100, 0));
        assertFalse(DecoyMath.expired(100, 100, 20));
    }

    @Test
    void aDecoyOnItsOwnerCrowdsThemAndOneAStepAwayDoesNot() {
        assertTrue(DecoyMath.crowds(new Vec3(0.5D, 64.0D, 0.5D), new Vec3(0.5D, 64.0D, 0.5D)));
        assertFalse(DecoyMath.crowds(new Vec3(0.5D, 64.0D, 0.5D), new Vec3(2.0D, 64.0D, 0.5D)));
    }

    @Test
    void theFirstSpotIsBehindTheOwnerAndEverySpotIsClearOfThem() {
        List<Vec3> facingSouth = DecoyMath.besideOffsets(0.0F);
        assertEquals(-DecoyMath.REACH, facingSouth.get(0).z(), 1.0E-9D);
        assertEquals(0.0D, facingSouth.get(0).x(), 1.0E-9D);
        for (Vec3 offset : DecoyMath.besideOffsets(137.0F)) {
            assertFalse(DecoyMath.crowds(Vec3.ZERO, offset));
        }
    }
}
