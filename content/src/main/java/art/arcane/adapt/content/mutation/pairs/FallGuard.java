package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fall protection after an ability launch, and the launch flag kinetics reads. {@link #arm} guards the first landing
 * after a launch; {@link #armNear} guards the next fall that ends inside a zone. Windburst smashes and wind charges
 * mark a launch without guarding it. Pistons, slime blocks and knockback never mark one.
 */
public final class FallGuard {
  /** How long a Windburst or wind charge launch counts as the current fall when no landing is seen. */
  public static final long WIND_LAUNCH_MILLIS = 10_000L;

  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final Id WINDBURST = Id.minecraft("windburst");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Map<UUID, Launch> LAUNCHES = new ConcurrentHashMap<>();
  private static final Map<UUID, Zone> ZONES = new ConcurrentHashMap<>();

  private FallGuard() {
  }

  /**
   * Cancels fall damage until the first landing after this launch, at most {@code maxMillis} from now, and marks the
   * fall as launched. Without {@code keepFallDistance} the fall distance gathered before the launch is dropped, so a
   * mace smash counts only the drop from the launch.
   */
  public static void arm(PlayerRef player, Adaptation<?> source, long maxMillis, boolean keepFallDistance) {
    if (!keepFallDistance) {
      player.setFallDistance(0F);
    }
    LAUNCHES.put(player.uuid(), new Launch(source.getId(), deadline(maxMillis), true, !player.isOnGround()));
  }

  /**
   * Cancels the next fall damage that lands within {@code radius} of {@code near} in the next {@code maxMillis}. Fall
   * distance is kept, and the fall does not count as launched.
   */
  public static void armNear(PlayerRef player, Adaptation<?> source, long maxMillis, Loc near, double radius) {
    ZONES.put(player.uuid(), new Zone(source.getId(), deadline(maxMillis), near, Math.max(0D, radius)));
  }

  /** True while the player's current fall began from an ability launch, a Windburst smash or a wind charge. */
  public static boolean launched(PlayerRef player) {
    return live(LAUNCHES, player.uuid()) != null;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(FallGuard::forget, FallGuard::clear));
  }

  static void forget(UUID player) {
    LAUNCHES.remove(player);
    ZONES.remove(player);
  }

  static void clear() {
    LAUNCHES.clear();
    ZONES.clear();
  }

  private static long deadline(long maxMillis) {
    return AdaptApi.clock().millis() + Math.max(0L, maxMillis);
  }

  private static <T extends Timed> @Nullable T live(Map<UUID, T> map, UUID player) {
    T entry = map.get(player);
    if (entry != null && entry.until() < AdaptApi.clock().millis()) {
      map.remove(player, entry);
      return null;
    }
    return entry;
  }

  private static void windLaunch(PlayerRef player) {
    LAUNCHES.compute(player.uuid(), (UUID id, Launch current) -> current != null && current.until() >= AdaptApi.clock().millis()
        ? current : new Launch(WINDBURST, deadline(WIND_LAUNCH_MILLIS), false, !player.isOnGround()));
  }

  private interface Timed {
    long until();
  }

  private record Launch(Id source, long until, boolean cancels, boolean airborne) implements Timed {
  }

  private record Zone(Id source, long until, Loc near, double radius) implements Timed {
    boolean covers(Loc at) {
      return near.sameWorld(at) && near.distanceSquared(at) <= radius * radius;
    }
  }

  /** Cancels guarded falls and follows launches to their landing; registered once through {@link #register}. */
  public static final class Watch {
    @Handle(priority = EventPriority.LOW)
    public void on(EntityDamageEvent e) {
      if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
        return;
      }
      Launch launch = live(LAUNCHES, player.uuid());
      if (launch != null && launch.cancels()) {
        LAUNCHES.remove(player.uuid(), launch);
        e.setCancelled(true);
        return;
      }
      Zone zone = live(ZONES, player.uuid());
      if (zone != null && zone.covers(player.location())) {
        ZONES.remove(player.uuid(), zone);
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerMoveEvent e) {
      if (LAUNCHES.isEmpty()) {
        return;
      }
      PlayerRef player = e.player();
      Launch launch = live(LAUNCHES, player.uuid());
      if (launch == null) {
        return;
      }
      boolean grounded = player.isOnGround() || player.isInWater() || player.isClimbing() || player.isFlying();
      if (!launch.airborne()) {
        if (!grounded) {
          LAUNCHES.replace(player.uuid(), launch, new Launch(launch.source(), launch.until(), launch.cancels(), true));
        }
        return;
      }
      if (grounded) {
        // The fall damage of this landing may follow the move in the same tick; drop the launch one tick later.
        AdaptApi.scheduler().runEntity(player, () -> LAUNCHES.remove(player.uuid(), launch), 1L);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerTeleportEvent e) {
      forget(e.player().uuid());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerChangedWorldEvent e) {
      forget(e.player().uuid());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerDeathEvent e) {
      forget(e.player().uuid());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityKnockbackEvent e) {
      EntityRef source = e.source();
      if (e.entity() instanceof PlayerRef player && source != null && WIND_CHARGE.equals(source.type())) {
        windLaunch(player);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityAttemptSmashAttackEvent e) {
      if (e.smashes() && e.entity() instanceof PlayerRef player && windburst(e.weapon())) {
        windLaunch(player);
      }
    }

    /** Spigot posts no smash attempt; a mace smash hit stands in for it. */
    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDamageByEntityEvent e) {
      if (MACE_SMASH.equals(e.damageType()) && e.damager() instanceof PlayerRef player
          && windburst(player.inventory().mainHand())) {
        windLaunch(player);
      }
    }

    private static boolean windburst(@Nullable ItemRef weapon) {
      return weapon != null && !weapon.isEmpty() && weapon.enchantmentLevel(WINDBURST) > 0;
    }
  }
}
