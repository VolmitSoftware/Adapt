package art.arcane.adapt.content.adaptation.kinetics;

final class KineticsJumpPhysics {
  static final double VANILLA_JUMP_STRENGTH = 0.42D;
  static final double VANILLA_JUMP_HEIGHT = heightForStrength(VANILLA_JUMP_STRENGTH);

  private static final double GRAVITY_PER_TICK = 0.08D;
  private static final double VERTICAL_DRAG = 0.98D;
  private static final double MAX_JUMP_STRENGTH = 4D;
  private static final int MAX_ASCENT_TICKS = 256;
  private static final int SEARCH_ITERATIONS = 80;

  private KineticsJumpPhysics() {
  }

  static double heightForStrength(double jumpStrength) {
    if (!Double.isFinite(jumpStrength) || jumpStrength <= 0D) {
      return 0D;
    }

    double height = 0D;
    double verticalVelocity = Math.min(jumpStrength, MAX_JUMP_STRENGTH);
    for (int tick = 0; tick < MAX_ASCENT_TICKS && verticalVelocity > 0D; tick++) {
      height += verticalVelocity;
      verticalVelocity = (verticalVelocity - GRAVITY_PER_TICK) * VERTICAL_DRAG;
    }
    return height;
  }

  /** Peak height and ticks until back at take-off height of a jump whose gravity is scaled for its first ticks. */
  static Flight flight(double jumpStrength, double gravityScale, long scaledTicks) {
    if (!Double.isFinite(jumpStrength) || jumpStrength <= 0D) {
      return new Flight(0D, 0);
    }

    double height = 0D;
    double peak = 0D;
    double verticalVelocity = Math.min(jumpStrength, MAX_JUMP_STRENGTH);
    int tick = 0;
    while (tick < MAX_ASCENT_TICKS * 2 && height >= 0D) {
      height += verticalVelocity;
      peak = Math.max(peak, height);
      double gravity = tick < scaledTicks ? GRAVITY_PER_TICK * gravityScale : GRAVITY_PER_TICK;
      verticalVelocity = (verticalVelocity - gravity) * VERTICAL_DRAG;
      tick++;
    }
    return new Flight(peak, tick);
  }

  record Flight(double peak, int airTicks) {
  }

  static double strengthForHeight(double targetHeight) {
    if (!Double.isFinite(targetHeight) || targetHeight <= 0D) {
      return 0D;
    }

    double low = 0D;
    double high = VANILLA_JUMP_STRENGTH;
    while (high < MAX_JUMP_STRENGTH && heightForStrength(high) < targetHeight) {
      high = Math.min(MAX_JUMP_STRENGTH, high * 2D);
    }

    if (heightForStrength(high) < targetHeight) {
      return high;
    }

    for (int iteration = 0; iteration < SEARCH_ITERATIONS; iteration++) {
      double midpoint = (low + high) * 0.5D;
      if (heightForStrength(midpoint) < targetHeight) {
        low = midpoint;
      } else {
        high = midpoint;
      }
    }
    return high;
  }

  static double bonusForHeight(double targetHeight) {
    return Math.max(0D, strengthForHeight(targetHeight) - VANILLA_JUMP_STRENGTH);
  }
}
