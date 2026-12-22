package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Nether's movement kernels, run on the client for prediction and on the server for validation. */
public final class NetherKernels {
  static final int IDLE = 0;
  static final int MOVING = 1;
  private static final Id LAVA = Id.minecraft("lava");
  private static final double EPSILON = 1.0E-6D;

  private NetherKernels() {
  }

  /**
   * Hellwalker lava swim: in lava the player swims like water. Moving input drives them along the look at
   * {@code speed}, {@code sprint} times that while {@code binding} is held, in the swim pose, holding the depth the look
   * gives; idle they keep lava's own drag and sink under gravity scaled to {@code buoyancy}.
   */
  public static MotionAbility lavaSwim(Id binding) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.fluid() != MotionBody.Fluid.LAVA) {
        return MotionResult.pass(aged);
      }
      double buoyancy = tuning.scalar("buoyancy", 0.15D);
      Vec3 look = unit(input.look());
      if (look == null || input.forward() <= 0F) {
        return MotionResult.act(aged, body.velocity()).withGravity(buoyancy);
      }
      boolean sprint = input.down(binding);
      double speed = tuning.scalar("speed", 0.12D) * (sprint ? tuning.scalar("sprint", 1.6D) : 1D);
      MotionResult result = MotionResult.act(aged, look.multiply(speed));
      return sprint ? result.withPose(Pose.SWIMMING) : result;
    };
  }

  /**
   * Lava Skater: while sprinting on a lava surface the player carves toward the look at {@code speed}, turning by
   * {@code carve} a tick, and a jump lifts them to {@code jumpLift}.
   */
  public static MotionAbility lavaSkate(Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!body.onGround() || !body.sprinting() || !LAVA.equals(body.blockAt(0D, -0.2D, 0D))) {
        return MotionResult.pass(aged);
      }
      Vec3 look = unit(input.look().withY(0D));
      if (look == null) {
        return MotionResult.pass(aged);
      }
      Vec3 current = body.velocity().withY(0D);
      Vec3 target = look.multiply(tuning.scalar("speed", 0.45D));
      Vec3 carved = current.add(target.subtract(current).multiply(tuning.scalar("carve", 0.3D)));
      if (input.pressed(VanillaAction.JUMP)) {
        return MotionResult.act(aged, carved.withY(tuning.scalar("jumpLift", 0.6D))).withCue(FxCue.of(cue));
      }
      return MotionResult.act(aged, carved.withY(body.velocity().y()));
    };
  }

  /**
   * An impulse the server arms with one charge: the next tick spends it and sends the player along the look at
   * {@code speed} plus {@code lift} upward: straight up when {@code upward} is set, level along the look when
   * {@code flat} is.
   */
  public static MotionAbility armedImpulse(Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Vec3 look = tuning.scalar("upward", 0D) > 0D ? Vec3.UP
          : tuning.scalar("flat", 0D) > 0D ? unit(input.look().withY(0D)) : unit(input.look());
      if (look == null) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = look.multiply(tuning.scalar("speed", 1.2D)).add(0D, tuning.scalar("lift", 0.3D), 0D);
      return MotionResult.act(aged, velocity).spending(1).withCue(FxCue.of(cue));
    };
  }

  /**
   * Warped Step: an armed charge moves the player along the look, level when {@code flat} is set, for {@code ticks}
   * ticks covering {@code distance} blocks with no gravity, stopping at a wall.
   */
  public static MotionAbility blink(Id cue) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      int ticks = Math.max(1, (int) tuning.scalar("ticks", 3D));
      double speed = tuning.scalar("distance", 6D) / ticks;
      if (aged.phase() == MOVING) {
        if (aged.phaseTicks() >= ticks || body.wallContact(0.5D).isPresent()) {
          return MotionResult.act(aged.enter(IDLE, Vec3.ZERO), Vec3.ZERO);
        }
        return MotionResult.act(aged, aged.memory().multiply(speed)).withGravity(0D);
      }
      if (aged.charges() < 1) {
        return MotionResult.pass(aged);
      }
      Vec3 aim = input.look();
      Vec3 look = tuning.scalar("flat", 0D) > 0D
          ? unit(new Vec3(tuning.scalar("aimX", aim.x()), 0D, tuning.scalar("aimZ", aim.z()))) : unit(aim);
      if (look == null) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged.enter(MOVING, look), look.multiply(speed))
          .withGravity(0D)
          .spending(1)
          .withCue(FxCue.of(cue));
    };
  }

  private static @Nullable Vec3 unit(Vec3 vector) {
    return vector.lengthSquared() <= EPSILON ? null : vector.normalize();
  }
}
