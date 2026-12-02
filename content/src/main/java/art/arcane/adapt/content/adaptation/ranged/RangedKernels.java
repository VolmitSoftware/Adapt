package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;
import java.util.Optional;

/**
 * Ranged's movement kernels. Each one watches Use while the body draws a bow: that is the draw, and its release is the
 * shot. Phase 1 is a draw in progress; its age is the draw time.
 */
public final class RangedKernels {
  static final int DRAWING = 1;
  /** Tuning scalar the server sets to 0 while no bow or crossbow is in hand, so a Use release that eats or blocks does nothing. */
  public static final String ARMED = "armed";
  /** Ticks of draw a bow needs before it shoots at all. */
  static final int MIN_DRAW_TICKS = 3;
  /** Ticks of draw for a full shot. */
  static final int FULL_DRAW_TICKS = 20;
  private static final double WALL_REACH = 0.4D;

  private RangedKernels() {
  }

  /**
   * Lunge Shot and Kick Shot: an airborne release kicks the body back against its aim by tuning {@code speed}, plus
   * tuning {@code lift}. With {@code offWall} the release needs wall contact, sneak and a charge, spends the charge and
   * kicks off along the wall normal too; the server hands out one charge per kick an airtime allows.
   */
  public static MotionAbility recoil(double speed, double lift, boolean offWall, int cooldownTicks, Id cue) {
    Objects.requireNonNull(cue, "cue");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.released(VanillaAction.USE)) {
        return MotionResult.pass(track(aged, body, input));
      }
      int drawn = aged.phase() == DRAWING ? aged.phaseTicks() : 0;
      MotionState idle = aged.enter(0, Vec3.ZERO);
      if (!armed(tuning) || drawn < MIN_DRAW_TICKS || aged.cooldownTicks() > 0 || body.onGround()) {
        return MotionResult.pass(idle);
      }
      if (offWall && (aged.charges() < 1 || !input.down(VanillaAction.SNEAK))) {
        return MotionResult.pass(idle);
      }
      Optional<WallContact> wall = offWall ? body.wallContact(WALL_REACH) : Optional.empty();
      if (offWall && wall.isEmpty()) {
        return MotionResult.pass(idle);
      }
      double push = tuning.scalar("speed", speed);
      Vec3 look = input.look();
      Vec3 kick = look.multiply(-push).add(0.0D, tuning.scalar("lift", lift), 0.0D);
      if (wall.isPresent()) {
        kick = kick.add(wall.get().normal().multiply(push * 0.6D));
      }
      MotionResult result = MotionResult.act(idle.withCooldown(cooldownTicks), body.velocity().add(kick)).withCue(FxCue.of(cue));
      return offWall ? result.spending(1) : result;
    };
  }

  /**
   * Recoil Hop: a full draw released in the air while aiming nearly straight down lifts the body by tuning
   * {@code lift}, replacing its fall.
   */
  public static MotionAbility hop(double lift, double steepness, int cooldownTicks, Id cue) {
    Objects.requireNonNull(cue, "cue");
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (!input.released(VanillaAction.USE)) {
        return MotionResult.pass(track(aged, body, input));
      }
      int drawn = aged.phase() == DRAWING ? aged.phaseTicks() : 0;
      MotionState idle = aged.enter(0, Vec3.ZERO);
      if (!armed(tuning) || drawn < FULL_DRAW_TICKS || aged.cooldownTicks() > 0 || body.onGround()
          || input.look().y() > -tuning.scalar("steepness", steepness)) {
        return MotionResult.pass(idle);
      }
      Vec3 velocity = body.velocity();
      Vec3 lifted = new Vec3(velocity.x(), Math.max(0.0D, velocity.y()) + tuning.scalar("lift", lift), velocity.z());
      return MotionResult.act(idle.withCooldown(cooldownTicks), lifted).withCue(FxCue.of(cue));
    };
  }

  /**
   * Air Draw: while Use is held in the air the fall is scaled by tuning {@code gravity} and capped at tuning
   * {@code fall}, for at most tuning {@code budget} ticks per draw.
   */
  public static MotionAbility airDraw(double gravity, double maxFall, int budgetTicks) {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState drawing = track(state.aged(), body, input);
      if (!armed(tuning) || drawing.phase() != DRAWING || body.onGround() || body.fluid() != MotionBody.Fluid.NONE
          || drawing.phaseTicks() > tuning.scalar("budget", budgetTicks)) {
        return MotionResult.pass(drawing);
      }
      Vec3 velocity = body.velocity();
      double fall = -tuning.scalar("fall", maxFall);
      MotionResult result = MotionResult.pass(drawing).withGravity(tuning.scalar("gravity", gravity));
      if (velocity.y() >= fall) {
        return result;
      }
      return new MotionResult(drawing, velocity.withY(fall), result.gravityScale(), null, 0, null, false, null, 0, null,
          null, 0.0D, false);
    };
  }

  static boolean armed(MotionTuning tuning) {
    return tuning.scalar(ARMED, 1D) > 0D;
  }

  /**
   * Enters the draw phase while Use is held on a drawn bow and leaves it once either stops, so a Use that eats, blocks,
   * charges a crossbow or finds no arrows draws nothing to release.
   */
  static MotionState track(MotionState state, MotionBody body, MotionInput input) {
    if (input.down(VanillaAction.USE) && body.drawingBow()) {
      return state.phase() == DRAWING ? state : state.enter(DRAWING, Vec3.ZERO);
    }
    return state.phase() == DRAWING ? state.enter(0, Vec3.ZERO) : state;
  }
}
