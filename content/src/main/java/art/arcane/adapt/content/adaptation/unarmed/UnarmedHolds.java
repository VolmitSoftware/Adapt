package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a real hold tells the Unarmed abilities on a platform with holds: the throws about to happen, the impact each
 * thrown creature made, and how a creature's mass scales a throw.
 */
public final class UnarmedHolds {
  /** A mass a throw is tuned for; heavier creatures fly shorter, lighter ones no farther than this. */
  public static final double REFERENCE_MASS = 20.0D;
  private static final double LIGHTEST_SCALE = 1.0D;
  private static final double HEAVIEST_SCALE = 0.35D;

  private static final Map<UUID, HoldImpact> IMPACTS = new ConcurrentHashMap<>();
  private static final Set<Throwing> WATCHERS = ConcurrentHashMap.newKeySet();

  private UnarmedHolds() {
  }

  /** Told just before a held creature is thrown, on the holder's thread. */
  @FunctionalInterface
  public interface Throwing {
    void throwing(PlayerRef holder, LivingRef target);
  }

  public static void watch(Throwing watcher) {
    WATCHERS.add(watcher);
  }

  public static void unwatch(Throwing watcher) {
    WATCHERS.remove(watcher);
  }

  static void throwing(PlayerRef holder, LivingRef target) {
    for (Throwing watcher : WATCHERS) {
      watcher.throwing(holder, target);
    }
  }

  /** Notes where a thrown creature struck, for whatever follows its flight. */
  public static void impacted(HoldImpact impact) {
    if (impact.thrown() != null) {
      IMPACTS.put(impact.thrown().uuid(), impact);
    }
  }

  /** The impact the creature made since last asked, or null. */
  public static @Nullable HoldImpact takeImpact(UUID creature) {
    return IMPACTS.remove(creature);
  }

  /** How far a throw carries a creature of {@code mass}: full at or under the reference mass, falling off above. */
  public static double throwScale(double mass) {
    if (!(mass > REFERENCE_MASS)) {
      return LIGHTEST_SCALE;
    }
    return Math.max(HEAVIEST_SCALE, Math.sqrt(REFERENCE_MASS / mass));
  }

  /** How long a creature of {@code mass} stays held, scaled down from {@code baseTicks} for heavy ones. */
  public static int holdTicks(double mass, int baseTicks) {
    return Math.max(20, (int) Math.round(baseTicks * throwScale(mass)));
  }

  /** The velocity of a throw along {@code look} with {@code force} and {@code lift}, scaled by the creature's mass. */
  public static Vec3 throwVelocity(Vec3 look, double force, double lift, double mass) {
    double scale = throwScale(mass);
    return look.normalize().multiply(force * scale).withY(lift * scale);
  }
}
