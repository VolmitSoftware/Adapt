package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.ImpulseSpec;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotionKernelTest {
    static final Id DASH = Id.adapt("agility/dash");
    static final ImpulseSpec SPEC = new ImpulseSpec(DASH, 1.2D, 0.3D, ImpulseSpec.Where.ANYWHERE, 20, 1, null);
    static final MotionAbility KERNEL = MotionKernels.impulseOnInput(SPEC);
    static final MotionState READY = MotionState.IDLE.withCharges(2);

    @Test
    void impulsePushesAlongTheLookOnPress() {
        MotionResult result = KERNEL.step(body(true), input(true, new Vec3(1.0D, 0.0D, 0.0D)), READY, MotionTuning.ofLevel(1));
        assertTrue(result.acted());
        assertNotNull(result.velocity());
        assertEquals(1.2D, result.velocity().x(), 1.0E-9D);
        assertEquals(0.3D, result.velocity().y(), 1.0E-9D);
        assertEquals(1, result.chargeSpend());
        assertEquals(20, result.state().cooldownTicks());
    }

    @Test
    void impulseWaitsForItsOwnPress() {
        MotionResult result = KERNEL.step(body(true), input(false, new Vec3(1.0D, 0.0D, 0.0D)), READY, MotionTuning.ofLevel(1));
        assertFalse(result.acted());
    }

    @Test
    void impulseRespectsCooldownAndCharges() {
        MotionInput press = input(true, new Vec3(0.0D, 0.0D, 1.0D));
        assertFalse(KERNEL.step(body(true), press, READY.withCooldown(5), MotionTuning.ofLevel(1)).acted());
        assertFalse(KERNEL.step(body(true), press, MotionState.IDLE, MotionTuning.ofLevel(1)).acted());
    }

    @Test
    void impulseCooldownRunsDownOneTickPerStep() {
        MotionResult result = KERNEL.step(body(true), input(false, Vec3.ZERO), READY.withCooldown(5), MotionTuning.ofLevel(1));
        assertEquals(4, result.state().cooldownTicks());
    }

    @Test
    void groundImpulseWaitsForTheGround() {
        MotionAbility hop = MotionKernels.impulseOnInput(new ImpulseSpec(DASH, 0.5D, 0.6D, ImpulseSpec.Where.GROUND, 0, 0, null));
        MotionInput press = input(true, new Vec3(0.0D, 0.0D, 1.0D));
        assertFalse(hop.step(body(false), press, READY, MotionTuning.ofLevel(1)).acted());
        assertTrue(hop.step(body(true), press, READY, MotionTuning.ofLevel(1)).acted());
    }

    @Test
    void tuningOverridesSpeed() {
        MotionTuning tuning = new MotionTuning(3, Map.of("speed", 2.0D));
        MotionResult result = KERNEL.step(body(true), input(true, new Vec3(0.0D, 0.0D, 1.0D)), READY, tuning);
        assertEquals(2.0D, result.velocity().z(), 1.0E-9D);
    }

    static MotionInput input(boolean pressed, Vec3 look) {
        return new MotionInput() {
            @Override
            public boolean down(VanillaAction action) {
                return false;
            }

            @Override
            public boolean pressed(VanillaAction action) {
                return false;
            }

            @Override
            public boolean released(VanillaAction action) {
                return false;
            }

            @Override
            public boolean down(Id binding) {
                return pressed;
            }

            @Override
            public boolean pressed(Id binding) {
                return pressed && binding.equals(DASH);
            }

            @Override
            public boolean released(Id binding) {
                return false;
            }

            @Override
            public float forward() {
                return 1.0F;
            }

            @Override
            public float strafe() {
                return 0.0F;
            }

            @Override
            public Vec3 look() {
                return look;
            }

            @Override
            public long tick() {
                return 7L;
            }
        };
    }

    static MotionBody body(boolean onGround) {
        return body(onGround, Vec3.ZERO, Vec3.ZERO);
    }

    static MotionBody body(boolean onGround, Vec3 position, Vec3 velocity) {
        return new MotionBody() {
            @Override
            public Vec3 position() {
                return position;
            }

            @Override
            public Vec3 velocity() {
                return velocity;
            }

            @Override
            public boolean onGround() {
                return onGround;
            }

            @Override
            public boolean sprinting() {
                return false;
            }

            @Override
            public Fluid fluid() {
                return Fluid.NONE;
            }

            @Override
            public Pose pose() {
                return Pose.STANDING;
            }

            @Override
            public double width() {
                return 0.6D;
            }

            @Override
            public double height() {
                return 1.8D;
            }

            @Override
            public Orientation orientation() {
                return Orientation.WORLD;
            }

            @Override
            public Optional<WallContact> wallContact(double reach) {
                return Optional.empty();
            }

            @Override
            public Id blockAt(double dx, double dy, double dz) {
                return Id.minecraft("air");
            }

            @Override
            public boolean collides(double dx, double dy, double dz) {
                return false;
            }

            @Override
            public double ledgeBelow(double maxDrop) {
                return -1.0D;
            }
        };
    }

    static List<Id> asked() {
        return List.of(DASH);
    }
}
