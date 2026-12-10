package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotionValidationTest {
    private static final Vec3 EAST = new Vec3(1.0D, 0.0D, 0.0D);
    private static final MotionTuning TUNING = MotionTuning.ofLevel(1);

    @Test
    void acceptsTheVelocityTheReplayProduces() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY, Vec3.ZERO,
            new Vec3(1.2D, 0.3D, 0.0D));
        assertTrue(verdict.accepted(), verdict.reason());
        assertEquals(1, verdict.state().charges());
        assertEquals(20, verdict.state().cooldownTicks());
    }

    @Test
    void rejectsAClientFasterThanTheReplay() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY, Vec3.ZERO,
            new Vec3(4.0D, 0.0D, 0.0D));
        assertFalse(verdict.accepted());
        assertEquals("speed", verdict.reason());
        assertEquals(MotionKernelTest.READY, verdict.state());
    }

    @Test
    void rejectsAnActFarFromTheServerPosition() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY,
            new Vec3(20.0D, 0.0D, 0.0D), new Vec3(1.2D, 0.3D, 0.0D));
        assertEquals("drift", verdict.reason());
    }

    @Test
    void aBlinkMayLandAsFarAsItsDisplacementAndKeepsItsDeparture() {
        MotionAbility blink = (MotionBody body, MotionInput input, MotionState state,
                               MotionTuning tuning) -> MotionResult.blink(state, new Vec3(12.0D, 0.0D, 0.0D)).phasing(4);
        MotionValidation.Verdict verdict = check(blink, MotionState.IDLE, new Vec3(12.0D, 0.0D, 0.0D), Vec3.ZERO);
        assertTrue(verdict.accepted(), verdict.reason());
        assertEquals(Vec3.ZERO, verdict.result().departure());
        assertEquals(4, verdict.result().noCollideTicks());
        assertEquals("drift", check(blink, MotionState.IDLE, new Vec3(21.0D, 0.0D, 0.0D), Vec3.ZERO).reason());
    }

    @Test
    void aBlinkClaimFarFromTheReplayArrivalIsRejected() {
        MotionAbility blink = (MotionBody body, MotionInput input, MotionState state,
                               MotionTuning tuning) -> MotionResult.blink(state, new Vec3(5.0D, 0.0D, 0.0D));
        MotionBody body = MotionKernelTest.body(true, new Vec3(0.0D, 64.0D, 0.0D), Vec3.ZERO);
        MotionValidation.Verdict verdict = MotionValidation.check(blink, body, press(), MotionState.IDLE, TUNING,
            new Vec3(0.0D, 64.0D, 7.0D), Vec3.ZERO, 0);
        assertFalse(verdict.accepted());
        assertEquals("drift", verdict.reason());
    }

    @Test
    void aBlinkLandsAtTheReplayArrivalAndGrantsNoReachForWhereTheClientStrayed() {
        MotionAbility blink = (MotionBody body, MotionInput input, MotionState state,
                               MotionTuning tuning) -> MotionResult.blink(state, new Vec3(5.0D, 0.0D, 0.0D));
        MotionBody body = MotionKernelTest.body(true, new Vec3(0.0D, 64.0D, 0.0D), Vec3.ZERO);
        MotionValidation.Verdict verdict = MotionValidation.check(blink, body, press(), MotionState.IDLE, TUNING,
            new Vec3(5.0D, 64.0D, 3.0D), Vec3.ZERO, 0);
        assertTrue(verdict.accepted(), verdict.reason());
        assertEquals(new Vec3(5.0D, 64.0D, 0.0D), verdict.arrival());
        assertEquals(5.0D + MotionValidation.MARGIN, verdict.reach(), 1.0E-9D);
    }

    @Test
    void rejectsNonFiniteNumbers() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY, Vec3.ZERO,
            new Vec3(Double.NaN, 0.0D, 0.0D));
        assertEquals("not finite", verdict.reason());
    }

    @Test
    void aKernelThatDoesNotActOnReplayIsHeldToCooldownAndMaxSpeed() {
        MotionAbility phased = (MotionBody body, MotionInput input, MotionState state,
                                   MotionTuning tuning) -> MotionResult.pass(state.aged());
        assertTrue(check(phased, MotionState.IDLE, Vec3.ZERO, new Vec3(0.5D, 0.0D, 0.0D)).accepted());
        assertEquals("cooldown", check(phased, MotionState.IDLE.withCooldown(3), Vec3.ZERO, EAST).reason());
        assertEquals("speed", check(phased, MotionState.IDLE, Vec3.ZERO, new Vec3(3.0D, 0.0D, 0.0D)).reason());
        MotionTuning fast = new MotionTuning(1, Map.of("maxSpeed", 4.0D));
        assertTrue(MotionValidation.check(phased, MotionKernelTest.body(true), press(), MotionState.IDLE, fast,
            Vec3.ZERO, new Vec3(3.0D, 0.0D, 0.0D), 0).accepted());
    }

    @Test
    void aKernelThatDoesNotActOnReplayKeepsTheChargesTheClientSpent() {
        MotionAbility phased = (MotionBody body, MotionInput input, MotionState state,
                                   MotionTuning tuning) -> MotionResult.pass(state.aged());
        MotionState charged = MotionState.IDLE.withCharges(2);
        MotionValidation.Verdict verdict = MotionValidation.check(phased, MotionKernelTest.body(true), press(), charged,
            TUNING, Vec3.ZERO, EAST, 1);
        assertTrue(verdict.accepted(), verdict.reason());
        assertEquals(1, verdict.result().chargeSpend());
        assertEquals(1, verdict.state().charges());
        assertEquals("charges", MotionValidation.check(phased, MotionKernelTest.body(true), press(), MotionState.IDLE,
            TUNING, Vec3.ZERO, EAST, 1).reason());
    }

    @Test
    void theReplayInputCarriesTheClientEdges() {
        MotionInput client = MotionKernelTest.input(true, EAST);
        int bits = MotionBits.pack(client, MotionKernelTest.asked());
        MotionInput replay = MotionBits.replay(bits, EAST, 9L);
        assertTrue(replay.pressed(MotionKernelTest.DASH));
        assertTrue(replay.down(MotionKernelTest.DASH));
        assertFalse(replay.released(MotionKernelTest.DASH));
        assertTrue(replay.following(MotionKernelTest.DASH));
        assertEquals(1.0F, replay.forward());
        assertEquals(0.0F, replay.strafe());
        assertEquals(9L, replay.tick());
        assertEquals(0, MotionBits.pack(MotionKernelTest.input(false, EAST), MotionKernelTest.asked()) & (7 << 24));
    }

    @Test
    void aKernelThatDoesNotActOnReplayGrantsNoToleranceAndDrivesNoMount() {
        MotionAbility idle = (MotionBody body, MotionInput input, MotionState state,
                              MotionTuning tuning) -> MotionResult.pass(state.aged());
        MotionValidation.Verdict verdict = MotionValidation.check(idle, MotionKernelTest.body(true),
            MotionBits.replay(0, EAST, 1L), MotionState.IDLE, TUNING, Vec3.ZERO, Vec3.ZERO, 0);
        assertTrue(verdict.accepted(), verdict.reason());
        assertFalse(verdict.replayed());
        assertEquals(0.0D, verdict.reach());
    }

    @Test
    void anActingReplayGrantsToleranceForTheSpeedItValidated() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY, Vec3.ZERO,
            new Vec3(1.2D, 0.3D, 0.0D));
        assertTrue(verdict.replayed());
        double speed = new Vec3(1.2D, 0.3D, 0.0D).length();
        assertEquals(speed * MotionValidation.SLACK + MotionValidation.MARGIN, verdict.reach(), 1.0E-9D);
    }

    @Test
    void aBlinkGrantsToleranceAsFarAsItsValidatedArrival() {
        MotionAbility blink = (MotionBody body, MotionInput input, MotionState state,
                               MotionTuning tuning) -> MotionResult.blink(state, new Vec3(12.0D, 0.0D, 0.0D));
        MotionValidation.Verdict verdict = check(blink, MotionState.IDLE, new Vec3(12.0D, 0.0D, 0.0D), Vec3.ZERO);
        assertTrue(verdict.replayed());
        assertEquals(12.0D + MotionValidation.MARGIN, verdict.reach(), 1.0E-9D);
    }

    @Test
    void anActingReplayThatMovesNothingGrantsNoTolerance() {
        MotionAbility crouch = (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) ->
            new MotionResult(state, null, 1.0D, Pose.SNEAKING, 0, null, true, null, 0, null, null, 0.0D, false);
        MotionValidation.Verdict verdict = check(crouch, MotionState.IDLE, Vec3.ZERO, Vec3.ZERO);
        assertTrue(verdict.accepted(), verdict.reason());
        assertEquals(0.0D, verdict.reach());
    }

    @Test
    void aRejectedActGrantsNoTolerance() {
        MotionValidation.Verdict verdict = check(MotionKernelTest.KERNEL, MotionKernelTest.READY, Vec3.ZERO,
            new Vec3(4.0D, 0.0D, 0.0D));
        assertFalse(verdict.replayed());
        assertEquals(0.0D, verdict.reach());
    }

    private static MotionValidation.Verdict check(MotionAbility kernel, MotionState state, Vec3 clientPosition,
                                                  Vec3 clientVelocity) {
        return MotionValidation.check(kernel, MotionKernelTest.body(true), press(), state, TUNING, clientPosition,
            clientVelocity, 0);
    }

    private static MotionInput press() {
        return MotionBits.replay(MotionBits.pack(MotionKernelTest.input(true, EAST), MotionKernelTest.asked()), EAST, 1L);
    }
}
