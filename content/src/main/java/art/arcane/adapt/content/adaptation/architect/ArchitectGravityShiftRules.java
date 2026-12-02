package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.content.declare.GravityDeclarations;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** The level, budget, reach and grace rules of Gravity Shift, free of any platform call. */
final class ArchitectGravityShiftRules {
  static final int MAX_LEVEL = 3;

  /** What one gravity key asks for. */
  enum Action {
    TURN, FLIP, FACE_PICK, HOME, STEP_BACK
  }

  private ArchitectGravityShiftRules() {
  }

  static @Nullable Action action(Binding binding) {
    if (binding.equals(GravityDeclarations.FLIP)) {
      return Action.FLIP;
    }
    if (binding.equals(GravityDeclarations.HOME)) {
      return Action.HOME;
    }
    if (binding.equals(GravityDeclarations.STEP_BACK)) {
      return Action.STEP_BACK;
    }
    if (binding.equals(GravityDeclarations.FACE_PICK)) {
      return Action.FACE_PICK;
    }
    return turn(binding) == null ? null : Action.TURN;
  }

  static @Nullable Turn turn(Binding binding) {
    if (binding.equals(GravityDeclarations.FLIP)) {
      return Turn.FLIP;
    }
    if (binding.equals(GravityDeclarations.AHEAD)) {
      return Turn.AHEAD;
    }
    if (binding.equals(GravityDeclarations.BEHIND)) {
      return Turn.BEHIND;
    }
    if (binding.equals(GravityDeclarations.LEFT)) {
      return Turn.LEFT;
    }
    if (binding.equals(GravityDeclarations.RIGHT)) {
      return Turn.RIGHT;
    }
    return null;
  }

  /** Level 1 turns onto walls, level 2 adds the flip, level 3 adds Face Pick; the way back is always open. */
  static boolean allowed(Action action, int level) {
    return switch (action) {
      case HOME, STEP_BACK, TURN -> level >= 1;
      case FLIP -> level >= 2;
      case FACE_PICK -> level >= 3;
    };
  }

  /** How far a solid face in the new down direction may be; 0 needs none. */
  static double faceReach(int level, double levelOneReach, double levelTwoReach) {
    if (level >= 3) {
      return 0.0D;
    }
    return level >= 2 ? levelTwoReach : levelOneReach;
  }

  static double byLevel(int level, double one, double two, double three) {
    if (level >= 3) {
      return three;
    }
    return level >= 2 ? two : one;
  }

  /** A negative budget setting means no limit: the player stays off world gravity until something sends them home. */
  static boolean unlimited(double budgetSeconds) {
    return budgetSeconds < 0.0D;
  }

  /** Budget ticks after {@code elapsedTicks}: drained while Adapt has turns, refilled at {@code refillRate} otherwise. */
  static double budget(double current, double max, double elapsedTicks, boolean shifted, double refillRate) {
    double next = shifted ? current - elapsedTicks : current + elapsedTicks * refillRate;
    return Math.max(0.0D, Math.min(max, next));
  }

  /** Fall damage after the grace distance; a fall deals about one point per block past three. */
  static double graceDamage(double damage, double graceBlocks) {
    return Math.max(0.0D, damage - graceBlocks);
  }

  /** The part of a move that went along {@code down}; only falling counts. */
  static double fallAlong(Vec3 from, Vec3 to, Vec3 down) {
    double along = (to.x() - from.x()) * down.x() + (to.y() - from.y()) * down.y() + (to.z() - from.z()) * down.z();
    return Math.max(0.0D, along);
  }

  static boolean beyondBuildLimits(double y, int minHeight, int maxHeight, double margin) {
    return y > maxHeight + margin || y < minHeight - margin;
  }
}
