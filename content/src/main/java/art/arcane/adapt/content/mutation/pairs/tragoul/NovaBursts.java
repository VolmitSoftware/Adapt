package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Corpse Explosion's blood nova as other abilities see it. A nova stamps each mob it strikes right before the damage
 * lands, so a hit from the player on a mob stamped this instant is a nova hit; the corpse it burst from is the
 * player's latest kill.
 */
final class NovaBursts {
  private static final long STAMP_WINDOW_MILLIS = 50L;
  private static final long CORPSE_WINDOW_MILLIS = 2_000L;
  private static final long CHAIN_SUPPRESSION_MILLIS = 5_000L;

  private static final long HOLD_WINDOW_MILLIS = 30_000L;
  private static final int MAX_HELD = 8;
  private static final Map<UUID, Queue<Held>> HELD = new ConcurrentHashMap<>();

  private final Map<UUID, Corpse> corpses = new ConcurrentHashMap<>();

  /**
   * Stamps a dying mob so its own pending nova, Corpse Explosion's or Plague Nova's, bursts at {@code damageFactor}
   * times its damage and {@code radiusBonus} blocks wider. Stamps from several abilities multiply and add. Call on the
   * corpse's thread before the death is handled.
   */
  static void scale(LivingRef corpse, double damageFactor, double radiusBonus) {
    if (Double.isFinite(damageFactor) && damageFactor >= 0D) {
      Double current = corpse.data().get(TragoulNova.SCALE_KEY);
      corpse.data().set(TragoulNova.SCALE_KEY, (current == null ? 1D : current) * damageFactor);
    }
    if (Double.isFinite(radiusBonus) && radiusBonus > 0D) {
      Double current = corpse.data().get(TragoulNova.RADIUS_BONUS_KEY);
      corpse.data().set(TragoulNova.RADIUS_BONUS_KEY, (current == null ? 0D : current) + radiusBonus);
    }
  }

  /**
   * Takes over the nova of a dying mob: it no longer bursts where it fell, and the burst it would have made waits for
   * {@link #release}. False, and nothing taken, when the corpse would not burst anyway or the owner has no nova.
   */
  static boolean hold(PlayerRef owner, LivingRef corpse) {
    if (suppressed(corpse) || Boolean.TRUE.equals(corpse.data().get(TragoulNova.HELD_KEY))) {
      return false;
    }
    double attributeMaxHealth = corpse.attributeValue(Attributes.MAX_HEALTH);
    double maxHealth = Double.isNaN(attributeMaxHealth) ? 20D : attributeMaxHealth;
    PlagueNova plague = standingPlague(owner);
    TragoulCorpseExplosion explosion = explosion();
    int explosionLevel = explosionLevel(owner);
    if (plague == null && (explosion == null || explosionLevel <= 0)) {
      return false;
    }
    double damage = plague != null ? plague.getNovaDamage(plague.getActiveLevel(owner), maxHealth)
        : explosion.getNovaDamage(explosionLevel, maxHealth);
    double radius = plague != null ? plague.getNovaRadius(plague.getActiveLevel(owner)) : explosion.getRadius(explosionLevel);
    Double scale = corpse.data().get(TragoulNova.SCALE_KEY);
    Double bonus = corpse.data().get(TragoulNova.RADIUS_BONUS_KEY);
    long now = System.currentTimeMillis();
    Queue<Held> queue = HELD.computeIfAbsent(owner.uuid(), (UUID ignored) -> new ConcurrentLinkedQueue<>());
    queue.removeIf((Held held) -> now - held.at() > HOLD_WINDOW_MILLIS);
    if (queue.size() >= MAX_HELD) {
      return false;
    }
    corpse.data().set(TragoulNova.HELD_KEY, Boolean.TRUE);
    queue.add(new Held(damage * (scale == null ? 1D : scale), radius + (bonus == null ? 0D : bonus),
        !Mutations.farmed(owner, corpse), now));
    return true;
  }

  /**
   * Fires the oldest nova {@link #hold} took from the owner, once, at {@code at} for {@code factor} times its damage
   * and {@code radiusBonus} blocks wider. Nothing happens when none is held. Call on the owner's thread.
   */
  static void release(PlayerRef owner, Loc at, double factor, double radiusBonus) {
    Queue<Held> queue = HELD.get(owner.uuid());
    Held held = queue == null ? null : queue.poll();
    if (held == null || System.currentTimeMillis() - held.at() > HOLD_WINDOW_MILLIS || !(factor > 0D)) {
      return;
    }
    double damage = held.damage() * factor;
    double radius = held.radius() + Math.max(0D, radiusBonus);
    PlagueNova plague = standingPlague(owner);
    if (plague != null) {
      plague.burstAt(owner, at, radius, damage, false, held.paid());
      return;
    }
    TragoulCorpseExplosion explosion = explosion();
    if (explosion != null) {
      explosion.burstAt(owner, at, radius, damage, held.paid());
    }
  }

  private static @Nullable PlagueNova standingPlague(PlayerRef owner) {
    PlagueNova plague = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    return plague == null || !plague.isEnabled() || plague.getActiveLevel(owner) <= 0 ? null : plague;
  }

  private record Held(double damage, double radius, boolean paid, long at) {
  }

  /** Corpse Explosion's working level for the player, lent by Plague Nova when it stands in. */
  static int explosionLevel(PlayerRef player) {
    TragoulCorpseExplosion explosion = explosion();
    return explosion == null ? 0
        : Mutations.level(explosion, (Adaptation<?> held) -> held.getActiveLevel(player));
  }

  static @Nullable TragoulCorpseExplosion explosion() {
    TragoulCorpseExplosion explosion = PairAbility.owned(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class);
    return explosion == null || !explosion.isEnabled() ? null : explosion;
  }

  /** Whether the nova struck {@code victim} this instant. */
  static boolean stampedNow(LivingRef victim) {
    Long stamp = victim.data().get(TragoulNova.NOVA_KEY);
    return stamp != null && Math.abs(System.currentTimeMillis() - stamp) <= STAMP_WINDOW_MILLIS;
  }

  /** Whether a nova struck {@code victim} recently enough that its own corpse will not burst. */
  static boolean suppressed(LivingRef victim) {
    Long stamp = victim.data().get(TragoulNova.NOVA_KEY);
    return stamp != null && System.currentTimeMillis() - stamp < CHAIN_SUPPRESSION_MILLIS;
  }

  /** The nova victim of this hit, when it is one the player's nova dealt. */
  static @Nullable LivingRef novaVictim(EntityDamageByEntityEvent e, PlayerRef player) {
    return e.damager() != null && e.damager().uuid().equals(player.uuid())
        && e.entity() instanceof LivingRef victim && stampedNow(victim) ? victim : null;
  }

  void killed(PlayerRef player, Loc at) {
    corpses.put(player.uuid(), new Corpse(at, System.currentTimeMillis()));
  }

  /** Where the player's latest corpse burst from, when it is fresh enough to be this nova's source. */
  @Nullable Loc corpse(PlayerRef player) {
    Corpse corpse = corpses.get(player.uuid());
    return corpse == null || System.currentTimeMillis() - corpse.at() > CORPSE_WINDOW_MILLIS ? null : corpse.where();
  }

  private record Corpse(Loc where, long at) {
  }
}
