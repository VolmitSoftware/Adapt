package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hellfire burns on creatures: soul-fire damage once a second, credited to the player who lit it. It is plain ability
 * damage, not fire, so it hurts fire-immune mobs, ignores Fire Resistance, lights no block and never spreads. A sear
 * goes out in water or rain; a scald does not and hurts more while the target is wet. Also remembers which player's
 * fire last lit a creature.
 */
public final class NetherBurn {
  private static final int PERIOD_TICKS = 20;
  private static final Map<UUID, Burn> BURNS = new ConcurrentHashMap<>();
  private static final Map<UUID, UUID> IGNITED = new ConcurrentHashMap<>();

  private NetherBurn() {
  }

  /** What burns on a creature now: who lit it, damage per second, ticks left and whether it is a scald. */
  public record Sear(UUID source, double dps, int ticksLeft, boolean scald) {
  }

  /**
   * Sears {@code target} for {@code ticks} at {@code dps}. A sear on a creature already burning keeps the higher dps
   * and restarts from {@code ticks}; it never stacks. False when {@code source} may not hurt the target.
   */
  public static boolean sear(PairAbility<?> owner, LivingRef target, double dps, int ticks, PlayerRef source) {
    return start(owner, target, dps, ticks, false, 1D, source);
  }

  /** {@link #sear} that water and rain do not put out; while the target is wet it deals {@code wetMultiplier} times. */
  public static boolean scald(PairAbility<?> owner, LivingRef target, double dps, int ticks, double wetMultiplier,
                              PlayerRef source) {
    return start(owner, target, dps, ticks, true, wetMultiplier, source);
  }

  public static @Nullable Sear state(LivingRef target) {
    Burn burn = BURNS.get(target.uuid());
    return burn == null ? null : burn.view();
  }

  /** Puts out a sear or scald on {@code target}. Vanilla fire is left alone. */
  public static void clear(LivingRef target) {
    Burn burn = BURNS.get(target.uuid());
    if (burn != null) {
      end(burn);
    }
  }

  /** On vanilla fire, or under a sear or scald. */
  public static boolean burningOrSeared(LivingRef target) {
    return target.fireTicks() > 0 || BURNS.containsKey(target.uuid());
  }

  /** The last player whose fire lit {@code target}, while it still burns or is seared. */
  public static @Nullable UUID ignitedBy(LivingRef target) {
    UUID player = IGNITED.get(target.uuid());
    if (player != null && !burningOrSeared(target)) {
      IGNITED.remove(target.uuid(), player);
      return null;
    }
    return player;
  }

  /** Records that {@code source}'s fire lit {@code target}, for fire the platform does not report (Brimstone). */
  public static void markIgnited(LivingRef target, PlayerRef source) {
    IGNITED.put(target.uuid(), source.uuid());
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(NetherBurn::forget, NetherBurn::clearAll));
  }

  private static boolean start(PairAbility<?> owner, LivingRef target, double dps, int ticks, boolean scald,
                               double wetMultiplier, PlayerRef source) {
    if (dps <= 0D || ticks <= 0 || !target.isValid() || target.isDead()
        || !TargetRules.harmable(owner, source, target)) {
      return false;
    }
    IGNITED.put(target.uuid(), source.uuid());
    Burn held = BURNS.get(target.uuid());
    if (held != null) {
      held.refresh(source, dps, ticks, scald, wetMultiplier);
      return true;
    }
    Burn burn = new Burn(target, source, dps, ticks, scald, wetMultiplier);
    BURNS.put(target.uuid(), burn);
    burn.task = AdaptApi.scheduler().repeatEntity(target, burn::pulse, PERIOD_TICKS, PERIOD_TICKS,
        () -> BURNS.remove(target.uuid(), burn));
    return true;
  }

  static boolean wet(EntityRef entity) {
    if (entity.isInWater()) {
      return true;
    }
    Loc at = entity.location();
    return entity.world().isRainingAt(at.blockX(), (int) Math.floor(at.y() + entity.height()), at.blockZ());
  }

  private static void end(Burn burn) {
    BURNS.remove(burn.target.uuid(), burn);
    TaskHandle task = burn.task;
    if (task != null) {
      task.cancel();
    }
  }

  private static void forget(UUID player) {
    for (Burn burn : List.copyOf(BURNS.values())) {
      if (burn.source.uuid().equals(player)) {
        end(burn);
      }
    }
    IGNITED.values().removeIf(player::equals);
  }

  private static void clearAll() {
    for (Burn burn : List.copyOf(BURNS.values())) {
      end(burn);
    }
    IGNITED.clear();
  }

  private static final class Burn {
    private final LivingRef target;
    private PlayerRef source;
    private double dps;
    private int ticksLeft;
    private boolean scald;
    private double wetMultiplier;
    private volatile @Nullable TaskHandle task;

    private Burn(LivingRef target, PlayerRef source, double dps, int ticks, boolean scald, double wetMultiplier) {
      this.target = target;
      this.source = source;
      this.dps = dps;
      this.ticksLeft = ticks;
      this.scald = scald;
      this.wetMultiplier = wetMultiplier;
    }

    private synchronized Sear view() {
      return new Sear(source.uuid(), dps, ticksLeft, scald);
    }

    private synchronized void refresh(PlayerRef by, double newDps, int ticks, boolean newScald, double newWet) {
      ticksLeft = ticks;
      scald = newScald;
      wetMultiplier = newWet;
      if (newDps >= dps) {
        dps = newDps;
        source = by;
      }
    }

    private void pulse() {
      double damage;
      PlayerRef credited;
      synchronized (this) {
        boolean wet = wet(target);
        if (!target.isValid() || target.isDead() || !source.isOnline() || ticksLeft <= 0 || wet && !scald) {
          end(this);
          return;
        }
        ticksLeft -= PERIOD_TICKS;
        damage = wet ? dps * Math.max(0D, wetMultiplier) : dps;
        credited = source;
      }
      AbilityDamage.deal(target, damage, credited);
      if (ticksLeft <= 0) {
        end(this);
      }
    }
  }

  /** Credits Fire Aspect, Flame and other player fire, and drops state with the creature. */
  public static final class Watch {
    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityCombustByEntityEvent e) {
      EntityRef combuster = e.combuster();
      if (combuster instanceof ProjectileRef projectile) {
        combuster = projectile.shooter();
      }
      if (combuster instanceof PlayerRef player && e.entity() instanceof LivingRef target && e.ticks() > 0) {
        IGNITED.put(target.uuid(), player.uuid());
      }
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityDeathEvent e) {
      forgetCreature(e.entity().uuid());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityRemoveEvent e) {
      forgetCreature(e.entity().uuid());
    }

    private static void forgetCreature(UUID id) {
      Burn burn = BURNS.get(id);
      if (burn != null) {
        end(burn);
      }
      IGNITED.remove(id);
    }
  }
}
