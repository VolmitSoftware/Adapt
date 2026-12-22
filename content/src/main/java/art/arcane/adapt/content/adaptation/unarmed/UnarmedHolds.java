package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * What a real hold tells the Unarmed abilities on a platform with holds: the throws about to happen, the impact each
 * thrown creature made, and how a creature's mass scales a throw.
 */
public final class UnarmedHolds {
  /** A mass a throw is tuned for; heavier creatures fly shorter, lighter ones no farther than this. */
  public static final double REFERENCE_MASS = 20.0D;
  private static final double LIGHTEST_SCALE = 1.0D;
  private static final double HEAVIEST_SCALE = 0.35D;
  private static final int PIN_SLOWNESS = 6;

  private static final Map<UUID, HoldImpact> IMPACTS = new ConcurrentHashMap<>();
  private static final Set<Throwing> WATCHERS = ConcurrentHashMap.newKeySet();
  private static final Set<Grabbing> GRAB_WATCHERS = ConcurrentHashMap.newKeySet();
  private static final Set<BiConsumer<PlayerRef, LivingRef>> SHOVE_WATCHERS = ConcurrentHashMap.newKeySet();

  private UnarmedHolds() {
  }

  /**
   * A mob {@code carrier} holds the mob {@code target} for {@code ticks} for {@code owner}: it cannot move or act, and
   * the hold ends on expiry, on the carrier's death or when either leaves the world. Players and bosses are never
   * held; false when the hold did not start.
   */
  public static boolean hold(LivingRef carrier, PlayerRef owner, LivingRef target, int ticks) {
    if (ticks <= 0 || carrier instanceof PlayerRef || target instanceof PlayerRef || target.has(EntityTrait.BOSS)
        || carrier.uuid().equals(target.uuid()) || !carrier.isValid() || carrier.isDead() || !target.isValid()
        || target.isDead() || !AdaptApi.scheduler().owns(target)) {
      return false;
    }
    if (HoldPort.current().available()) {
      HoldSpec spec = HoldSpec.builder(Double.MAX_VALUE)
          .handOffset(new Vec3(0D, carrier.height() * 0.6D, carrier.width() * 0.75D))
          .breakFree(HoldSpec.BreakFree.NEVER)
          .maxTicks(ticks)
          .build();
      return HoldPort.current().begin(carrier, target, spec).isPresent();
    }
    pin(carrier, target, ticks);
    return true;
  }

  /** Without real holds: the target stands where it is, slowed to a crawl, until the time is up or the carrier dies. */
  private static void pin(LivingRef carrier, LivingRef target, int ticks) {
    target.addEffect(EffectInstance.of(UnarmedPressure.SLOWNESS, ticks, PIN_SLOWNESS));
    int[] left = {ticks};
    TaskHandle[] task = new TaskHandle[1];
    Runnable stop = () -> {
      if (task[0] != null) {
        task[0].cancel();
      }
    };
    task[0] = AdaptApi.scheduler().repeatEntity(target, () -> {
      if (--left[0] < 0 || !target.isValid() || target.isDead() || !carrier.isValid() || carrier.isDead()) {
        stop.run();
        return;
      }
      target.setVelocity(new Vec3(0D, Math.min(0D, target.velocity().y()), 0D));
    }, 1L, 1L, stop);
  }

  /** The input that let a held creature go. */
  public enum Release {
    /** The next bare-hand hit. */
    NEXT_HIT,
    /** Letting go of sneak. */
    SNEAK_RELEASE,
    /** Letting go of the grapple key. */
    KEY
  }

  /** Told just before a held creature is thrown, on the holder's thread. */
  @FunctionalInterface
  public interface Throwing {
    void thrown(PlayerRef holder, LivingRef target, Release cause);
  }

  /** Told when a grab takes hold ({@code held} true) and when a sneaking hit fails to grab ({@code target} null). */
  @FunctionalInterface
  public interface Grabbing {
    void grab(PlayerRef holder, @Nullable LivingRef target, boolean held);
  }

  public static void watch(Throwing watcher) {
    WATCHERS.add(watcher);
  }

  public static void unwatch(Throwing watcher) {
    WATCHERS.remove(watcher);
  }

  static void throwing(PlayerRef holder, LivingRef target, Release cause) {
    for (Throwing watcher : WATCHERS) {
      watcher.thrown(holder, target, cause);
    }
  }

  public static void watchGrab(Grabbing watcher) {
    GRAB_WATCHERS.add(watcher);
  }

  public static void unwatchGrab(Grabbing watcher) {
    GRAB_WATCHERS.remove(watcher);
  }

  static void grabbed(PlayerRef holder, @Nullable LivingRef target, boolean held) {
    for (Grabbing watcher : GRAB_WATCHERS) {
      watcher.grab(holder, target, held);
    }
  }

  /** Told when a player sends a creature flying: sprint punch, throw, landing wave or clap push. */
  public static void watchShove(BiConsumer<PlayerRef, LivingRef> watcher) {
    SHOVE_WATCHERS.add(watcher);
  }

  public static void unwatchShove(BiConsumer<PlayerRef, LivingRef> watcher) {
    SHOVE_WATCHERS.remove(watcher);
  }

  /** Reports that {@code player} just sent {@code target} flying, for {@link #watchShove} watchers. */
  public static void shoved(PlayerRef player, LivingRef target) {
    for (BiConsumer<PlayerRef, LivingRef> watcher : SHOVE_WATCHERS) {
      watcher.accept(player, target);
    }
  }

  /** Reports every creature in {@code targets} as shoved by {@code player}. */
  public static void shoved(PlayerRef player, Iterable<LivingRef> targets) {
    if (SHOVE_WATCHERS.isEmpty()) {
      return;
    }
    for (LivingRef target : targets) {
      shoved(player, target);
    }
  }

  /** Notes where a thrown creature struck, for whatever follows its flight. */
  public static void impacted(HoldImpact impact) {
    IMPACTS.put(impact.thrown().uuid(), impact);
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
