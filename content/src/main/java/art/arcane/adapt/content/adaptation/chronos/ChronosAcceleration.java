package art.arcane.adapt.content.adaptation.chronos;

/** The numbers of real tick acceleration: how a repeat use raises the factor and what the bottle pays for it. */
public final class ChronosAcceleration {
  private ChronosAcceleration() {
  }

  /** The factor after one more use: 2 on a block at normal speed, double the current one after, never past {@code cap}. */
  public static double nextFactor(double current, double cap) {
    double ceiling = Double.isFinite(cap) ? Math.max(1D, cap) : 1D;
    double base = Double.isFinite(current) && current > 1D ? current * 2D : 2D;
    return Math.min(ceiling, base);
  }

  /** The cap at {@code level}: {@code base + perLevel * (level - 1)}, held under the server's {@code hardCap}. */
  public static double cap(double base, double perLevel, int level, double hardCap) {
    double scaled = base + perLevel * Math.max(0, level - 1);
    double limit = Double.isFinite(hardCap) ? Math.max(1D, hardCap) : 1D;
    return Double.isFinite(scaled) ? Math.max(1D, Math.min(limit, scaled)) : 1D;
  }

  /** Stored seconds a run of {@code ticks} at {@code factor} costs: the extra game time it makes, times {@code rate}. */
  public static double cost(double factor, int ticks, double rate) {
    if (!Double.isFinite(factor) || factor <= 1D || ticks <= 0 || !Double.isFinite(rate) || rate <= 0D) {
      return 0D;
    }
    return (factor - 1D) * (ticks / 20D) * rate;
  }

  /** The longest run at {@code factor} that {@code storedSeconds} pays for, at most {@code maxTicks}. */
  public static int affordableTicks(double factor, double storedSeconds, double rate, int maxTicks) {
    if (!Double.isFinite(storedSeconds) || storedSeconds <= 0D || maxTicks <= 0) {
      return 0;
    }
    double perTick = cost(factor, 1, rate);
    if (perTick <= 0D) {
      return maxTicks;
    }
    return (int) Math.max(0L, Math.min(maxTicks, (long) Math.floor(storedSeconds / perTick + 1.0E-9D)));
  }
}
