package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoldMathTest {
    @Test
    void massGrowsWithBoxAndHealth() {
        double chicken = HoldMath.mass(0.4D, 0.7D, 4.0D);
        double zombie = HoldMath.mass(0.6D, 1.95D, 20.0D);
        double golem = HoldMath.mass(1.4D, 2.7D, 100.0D);
        assertTrue(chicken < zombie);
        assertTrue(zombie < golem);
        assertEquals(0.6D * 0.6D * 1.95D * HoldMath.VOLUME_MASS + 20.0D * HoldMath.HEALTH_MASS, zombie, 1.0E-9D);
    }

    @Test
    void unbreakableBlockCannotBeHeld() {
        assertFalse(HoldMath.holdable(HoldMath.blockMass(-1.0F), 10_000.0D));
        assertTrue(HoldMath.holdable(HoldMath.blockMass(1.5F), 100.0D));
        assertFalse(HoldMath.holdable(HoldMath.blockMass(50.0F), 100.0D));
    }

    @Test
    void holdableRefusesOverCapAndZero() {
        assertTrue(HoldMath.holdable(50.0D, 50.0D));
        assertFalse(HoldMath.holdable(50.1D, 50.0D));
        assertFalse(HoldMath.holdable(0.0D, 50.0D));
    }

    @Test
    void untimedHoldLastsUntilReleased() {
        assertEquals(0, HoldMath.limitTicks(0, HoldSpec.BreakFree.NEVER, 40.0D, 100.0D, false));
    }

    @Test
    void heavierTargetsBreakFreeSooner() {
        int light = HoldMath.limitTicks(200, HoldSpec.BreakFree.BY_MASS, 10.0D, 100.0D, false);
        int heavy = HoldMath.limitTicks(200, HoldSpec.BreakFree.BY_MASS, 90.0D, 100.0D, false);
        assertTrue(heavy < light);
        assertTrue(heavy >= HoldMath.MIN_LIMIT);
    }

    @Test
    void playersAreHeldForHalfAsLongUnderTheFloatingKick() {
        int mob = HoldMath.limitTicks(160, HoldSpec.BreakFree.NEVER, 70.0D, 100.0D, false);
        int player = HoldMath.limitTicks(120, HoldSpec.BreakFree.JUMP_TAPS, 70.0D, 100.0D, true);
        assertEquals(160, mob);
        assertEquals(60, player);
        assertEquals(HoldMath.PLAYER_MAX_LIMIT, HoldMath.limitTicks(0, HoldSpec.BreakFree.JUMP_TAPS, 70.0D, 100.0D, true));
    }

    @Test
    void slowScalesWithMassAndIsCapped() {
        assertEquals(0.15D, HoldMath.holderSlow(0.3D, 0.0D, 100.0D), 1.0E-9D);
        assertEquals(0.3D, HoldMath.holderSlow(0.3D, 100.0D, 100.0D), 1.0E-9D);
        assertEquals(HoldMath.MAX_SLOW, HoldMath.holderSlow(5.0D, 100.0D, 100.0D), 1.0E-9D);
    }

    @Test
    void throwFollowsLookWithLiftAndMassSlowsIt() {
        Vec3 light = HoldMath.throwVelocity(new Vec3(0.0D, 0.0D, 2.0D), 0.0D, 100.0D);
        Vec3 heavy = HoldMath.throwVelocity(new Vec3(0.0D, 0.0D, 2.0D), 100.0D, 100.0D);
        assertEquals(HoldMath.BASE_THROW_SPEED, light.z(), 1.0E-9D);
        assertEquals(HoldMath.THROW_LIFT, light.y(), 1.0E-9D);
        assertEquals(HoldMath.BASE_THROW_SPEED * (1.0D - HoldMath.MASS_THROW_SHARE), heavy.z(), 1.0E-9D);
        assertEquals(new Vec3(0.0D, HoldMath.THROW_LIFT, 0.0D), HoldMath.throwVelocity(Vec3.ZERO, 1.0D, 10.0D));
    }

    @Test
    void impactNeedsSpeedAndIsCapped() {
        assertEquals(0.0D, HoldMath.impactDamage(HoldMath.IMPACT_THRESHOLD, 80.0D), 1.0E-9D);
        double hit = HoldMath.impactDamage(1.2D, 80.0D);
        assertTrue(hit > 0.0D);
        assertEquals(hit * HoldMath.CONTACT_SHARE, HoldMath.contactDamage(1.2D, 80.0D), 1.0E-9D);
        assertEquals(HoldMath.MAX_IMPACT_DAMAGE, HoldMath.impactDamage(50.0D, 10_000.0D), 1.0E-9D);
    }

    @Test
    void struggleRisesOverTheHold() {
        float early = HoldMath.struggle(10, 100, 50.0D, 100.0D);
        float late = HoldMath.struggle(90, 100, 50.0D, 100.0D);
        assertTrue(early < late);
        assertTrue(late <= 1.0F);
    }

    @Test
    void handIsInFrontRightAndBelowTheEye() {
        Vec3 eye = new Vec3(0.0D, 10.0D, 0.0D);
        Vec3 hand = HoldMath.handPoint(eye, 0.0F, 0.0F, 0.0F, Vec3.ZERO);
        assertEquals(-HoldMath.HAND_SIDE, hand.x(), 1.0E-9D);
        assertEquals(10.0D - HoldMath.HAND_DROP, hand.y(), 1.0E-9D);
        assertEquals(HoldMath.HAND_REACH, hand.z(), 1.0E-9D);
        Vec3 turned = HoldMath.handPoint(eye, 90.0F, 0.0F, 90.0F, Vec3.ZERO);
        assertEquals(-HoldMath.HAND_REACH, turned.x(), 1.0E-9D);
        assertEquals(-HoldMath.HAND_SIDE, turned.z(), 1.0E-9D);
    }

    @Test
    void seatCentresTheHeldBodyOnTheHand() {
        assertEquals(new Vec3(1.0D, 1.0D, 1.0D), HoldMath.seatPoint(new Vec3(1.0D, 2.0D, 1.0D), 2.0D));
    }

    @Test
    void shakeIsStillWithoutStruggle() {
        assertEquals(0.0D, HoldMath.shake(0.0F, 3.0D).length(), 1.0E-12D);
        assertTrue(HoldMath.shake(1.0F, 0.4D).length() <= 0.06D * Math.sqrt(2.25D) + 1.0E-9D);
    }
}
