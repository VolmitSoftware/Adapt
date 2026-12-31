package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.volmlib.util.math.M;

import java.util.concurrent.atomic.AtomicInteger;

public final class FxBudget {
  public static final int GLOBAL_PACKET_BUDGET = 10_000;
  public static final int PER_EMITTER_PARTICLE_CAP = 256;
  public static final int PER_VIEWER_EMISSION_CAP = 64;
  /** The most players a sound may reach before decorative ones are counted for each listener. */
  static final int CROWD = 16;
  /** Decorative sounds one listener in a crowd gets per viewer snapshot. */
  static final int CROWD_SOUND_CAP = 12;
  private static final double FAR_SOUND_CUT = 2D / 3D;
  private static final long TPS_SAMPLE_INTERVAL_MS = 1_000L;
  private static final long BAND_UPGRADE_HOLD_MS = 1_000L;
  private static final long PACKET_AVERAGE_MAX_AGE_SECONDS = 2L;
  private static final Object SAMPLE_LOCK = new Object();
  private static final Object PACKET_WINDOW_LOCK = new Object();
  private static final AtomicInteger USED_PACKETS = new AtomicInteger();
  private static volatile double cachedTps = 20.0D;
  private static volatile int appliedBand = 0;
  private static volatile long lastSampleAt = 0L;
  private static volatile boolean tpsUnavailable = false;
  private static int candidateBand = 0;
  private static long candidateSince = 0L;
  private static long packetWindowSecond = Long.MIN_VALUE;
  private static long packetWindowTotal = 0L;
  private static int packetWindowTicks = 0;
  private static volatile long averagedPacketSecond = Long.MIN_VALUE;
  private static volatile double averagedPacketsPerTick = 0.0D;

  private FxBudget() {
  }

  public static double densityScalar(FxPriority priority) {
    sampleIfDue();
    int band = appliedBand;
    return switch (band) {
      case 0 -> 1.0D;
      case 1 -> taperScalar();
      case 2 -> priority == FxPriority.GAMEPLAY || priority == FxPriority.COMBAT ? 0.25D : 0.0D;
      case 3 -> priority == FxPriority.GAMEPLAY ? 0.10D : 0.0D;
      default -> priority == FxPriority.GAMEPLAY ? 0.05D : 0.0D;
    };
  }

  public static int tryConsume(FxPriority priority, int particleTimesViewers) {
    if (priority == null || particleTimesViewers <= 0) {
      return 0;
    }

    int ceiling = shedCeiling(priority);
    while (true) {
      int used = USED_PACKETS.get();
      int available = ceiling - used;
      if (available <= 0) {
        return 0;
      }

      int granted = Math.min(particleTimesViewers, available);
      if (USED_PACKETS.compareAndSet(used, used + granted)) {
        return granted;
      }
    }
  }

  /** Gives back packets that were granted this tick and not sent. */
  static void refund(int packets) {
    if (packets > 0) {
      USED_PACKETS.updateAndGet((int used) -> Math.max(0, used - packets));
    }
  }

  /** Emissions a viewer may have had this tick for one more of {@code priority} to reach them. */
  static int emissionCeiling(FxPriority priority) {
    return (PER_VIEWER_EMISSION_CAP * shedPercent(priority)) / 100;
  }

  /**
   * Decorative sounds a listener in a crowd may have had for one more of {@code priority} to reach them, from
   * {@code share} of its range away. Far sounds stop first, so near ones still find room.
   */
  static int soundCeiling(FxPriority priority, double share) {
    double near = 1D - (FAR_SOUND_CUT * Math.clamp(share, 0D, 1D));
    return (int) Math.ceil(CROWD_SOUND_CAP * near * shedPercent(priority) / 100D);
  }

  static void resetTick() {
    foldTick(M.ms(), USED_PACKETS.getAndSet(0));
  }

  static void foldTick(long now, int packets) {
    long second = Math.floorDiv(now, 1_000L);
    synchronized (PACKET_WINDOW_LOCK) {
      if (second != packetWindowSecond) {
        if (packetWindowTicks > 0) {
          averagedPacketsPerTick = packetWindowTotal / (double) packetWindowTicks;
          averagedPacketSecond = packetWindowSecond;
        }
        packetWindowSecond = second;
        packetWindowTotal = 0L;
        packetWindowTicks = 0;
      }
      packetWindowTotal += Math.max(0, packets);
      packetWindowTicks++;
    }
  }

  public static int usedPackets() {
    return USED_PACKETS.get();
  }

  public static double averagePacketsPerTick(long now) {
    long age = Math.floorDiv(now, 1_000L) - averagedPacketSecond;
    return age >= 0L && age <= PACKET_AVERAGE_MAX_AGE_SECONDS ? averagedPacketsPerTick : 0.0D;
  }

  public static int shedBand() {
    sampleIfDue();
    return appliedBand;
  }

  private static int shedCeiling(FxPriority priority) {
    return (GLOBAL_PACKET_BUDGET * shedPercent(priority)) / 100;
  }

  private static int shedPercent(FxPriority priority) {
    return switch (priority) {
      case GAMEPLAY -> 100;
      case COMBAT -> 95;
      case TRANSITION -> 80;
      case TRAIL -> 65;
      case AMBIENT -> 50;
    };
  }

  private static double taperScalar() {
    double tps = cachedTps;
    double clamped = Math.max(17.0D, Math.min(19.0D, tps));
    return 0.5D + (0.25D * (clamped - 17.0D));
  }

  private static void sampleIfDue() {
    long now = M.ms();
    if (now - lastSampleAt < TPS_SAMPLE_INTERVAL_MS) {
      return;
    }

    synchronized (SAMPLE_LOCK) {
      if (now - lastSampleAt < TPS_SAMPLE_INTERVAL_MS) {
        return;
      }

      lastSampleAt = now;
      double tps = sampleTps();
      cachedTps = tps;
      int measured = bandOf(tps);
      int applied = appliedBand;
      if (measured >= applied) {
        appliedBand = measured;
        candidateBand = measured;
        candidateSince = now;
        return;
      }

      if (measured != candidateBand) {
        candidateBand = measured;
        candidateSince = now;
        return;
      }

      if (now - candidateSince >= BAND_UPGRADE_HOLD_MS) {
        appliedBand = measured;
      }
    }
  }

  private static int bandOf(double tps) {
    if (tps >= 19.0D) {
      return 0;
    }
    if (tps >= 17.0D) {
      return 1;
    }
    if (tps >= 15.0D) {
      return 2;
    }
    if (tps >= 12.0D) {
      return 3;
    }
    return 4;
  }

  private static double sampleTps() {
    if (tpsUnavailable) {
      return 20.0D;
    }

    try {
      return AdaptPorts.get(TpsPort.class, TpsPort.NONE).recentTps();
    } catch (Throwable ignored) {
      tpsUnavailable = true;
      return 20.0D;
    }
  }
}
