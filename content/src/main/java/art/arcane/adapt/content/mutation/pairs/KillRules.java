package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One damage ledger per creature life: when it last took environmental damage (the grinder signs: falls, suffocation,
 * drowning, cramming, contact, lava, hot floors and block fire) and how much each player dealt it. Entries go on death
 * and removal.
 */
public final class KillRules {
  /** A kill this soon after environmental damage counts as farmed for callers that ask. */
  public static final long FARM_WINDOW_MILLIS = 10_000L;
  /** How long a {@link #barren} mark waits for its killing blow. */
  public static final long BARREN_MARK_MILLIS = 1_000L;

  private static final Set<DamageCause> ENVIRONMENTAL = EnumSet.of(DamageCause.FALL, DamageCause.SUFFOCATION,
      DamageCause.DROWNING, DamageCause.CRAMMING, DamageCause.CONTACT, DamageCause.LAVA, DamageCause.HOT_FLOOR,
      DamageCause.FIRE);
  private static final Map<UUID, Life> LIVES = new ConcurrentHashMap<>();

  private KillRules() {
  }

  /**
   * Call as {@code source} deals what may be the killing blow: if {@code victim} dies within
   * {@link #BARREN_MARK_MILLIS} and {@code owner} has not hit it within {@code ownerHitWindowMillis}, the death drops
   * no XP, and no items when {@code clearDrops}. Ability damage in the owner's name does not count as their hit.
   */
  public static void barren(LivingRef victim, UUID owner, Id source, long ownerHitWindowMillis, boolean clearDrops) {
    life(victim.uuid()).barren = new Barren(owner, source, AdaptApi.clock().millis(), ownerHitWindowMillis, clearDrops);
  }

  /** The creature took environmental damage within {@code withinMillis}. */
  public static boolean environmentalRecently(LivingRef entity, long withinMillis) {
    Life life = LIVES.get(entity.uuid());
    return life != null && life.environmentalAt > 0L
        && AdaptApi.clock().millis() - life.environmentalAt <= withinMillis;
  }

  /** The share of the victim's max health {@code player} dealt this life, 0 to 1. */
  public static double playerShare(LivingRef victim, UUID player) {
    Life life = LIVES.get(victim.uuid());
    Hits hits = life == null ? null : life.players.get(player);
    double max = victim.maxHealth();
    return hits == null || max <= 0D ? 0D : Math.min(1D, hits.damage / max);
  }

  /** The online player who dealt the victim the most damage this life, or null. */
  public static @Nullable PlayerRef topDealer(LivingRef victim) {
    Life life = LIVES.get(victim.uuid());
    if (life == null) {
      return null;
    }
    PlayerRef top = null;
    double most = 0D;
    for (Map.Entry<UUID, Hits> entry : life.players.entrySet()) {
      PlayerRef player = entry.getValue().damage > most ? AdaptApi.platform().host().player(entry.getKey()) : null;
      if (player != null) {
        top = player;
        most = entry.getValue().damage;
      }
    }
    return top;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Ledger());
    registrar.listener(new PairStateCleanup((UUID player) -> { }, LIVES::clear));
  }

  private static Life life(UUID entity) {
    return LIVES.computeIfAbsent(entity, (UUID id) -> new Life());
  }

  private static @Nullable UUID dealer(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return null;
    }
    EntityRef damager = hit.damager();
    if (damager instanceof ProjectileRef projectile) {
      damager = projectile.shooter();
    }
    return damager instanceof PlayerRef player ? player.uuid() : null;
  }

  private static final class Life {
    private final Map<UUID, Hits> players = new ConcurrentHashMap<>();
    private volatile long environmentalAt;
    private volatile Barren barren;
  }

  private static final class Hits {
    private double damage;
    private long lastHitAt;
  }

  private record Barren(UUID owner, Id source, long markedAt, long ownerHitWindowMillis, boolean clearDrops) {
  }

  /** Feeds and reads the ledger; registered once through {@link #register}. */
  public static final class Ledger {
    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDamageEvent e) {
      if (e.isCancelled() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
        return;
      }
      long now = AdaptApi.clock().millis();
      if (ENVIRONMENTAL.contains(e.cause())) {
        life(victim.uuid()).environmentalAt = now;
      }
      UUID player = dealer(e);
      if (player == null) {
        return;
      }
      Hits hits = life(victim.uuid()).players.computeIfAbsent(player, (UUID id) -> new Hits());
      synchronized (hits) {
        hits.damage += Math.min(e.finalDamage(), Math.max(0D, victim.health()));
        if (!AbilityDamage.dealing()) {
          hits.lastHitAt = now;
        }
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void barren(EntityDeathEvent e) {
      Life life = LIVES.get(e.entity().uuid());
      Barren barren = life == null ? null : life.barren;
      long now = AdaptApi.clock().millis();
      if (barren == null || now - barren.markedAt() > BARREN_MARK_MILLIS) {
        return;
      }
      Hits owner = life.players.get(barren.owner());
      if (owner != null && owner.lastHitAt > 0L && now - owner.lastHitAt <= barren.ownerHitWindowMillis()) {
        return;
      }
      e.setDroppedExp(0);
      if (barren.clearDrops()) {
        e.drops().clear();
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void forget(EntityDeathEvent e) {
      LIVES.remove(e.entity().uuid());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityRemoveEvent e) {
      LIVES.remove(e.entity().uuid());
    }
  }
}
