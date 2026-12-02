package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * A server-started move the client predicts: entering phase {@link #SHIFT} moves the body by the remembered offset in
 * one tick, passing through blocks for a moment, and the kernel goes idle again.
 */
public final class TragoulShift implements MotionAbility {
  public static final int SHIFT = 1;
  static final int PHASE_TICKS = 2;

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    if (state.phase() != SHIFT) {
      return MotionResult.pass(state);
    }
    return MotionResult.blink(state.enter(0, Vec3.ZERO), state.memory()).phasing(PHASE_TICKS);
  }

  /** Moves the player to {@code to} as one predicted move; false where server-started moves do not exist. */
  public static boolean move(PlayerRef player, Loc to) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available() || !player.location().sameWorld(to)) {
      return false;
    }
    motion.grant(player, TragOulDeclarations.KERNEL_SHIFT, MotionTuning.ofLevel(1));
    Vec3 offset = to.position().subtract(player.location().position());
    return motion.enter(player, TragOulDeclarations.KERNEL_SHIFT, SHIFT, offset);
  }
}
