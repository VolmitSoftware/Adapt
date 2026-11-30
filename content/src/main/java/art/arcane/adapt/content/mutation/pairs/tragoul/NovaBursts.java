package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Corpse Explosion's blood nova as other abilities see it. A nova stamps each mob it strikes right before the damage
 * lands, so a hit from the player on a mob stamped this instant is a nova hit; the corpse it burst from is the
 * player's latest kill.
 */
final class NovaBursts {
  private static final long STAMP_WINDOW_MILLIS = 50L;
  private static final long CORPSE_WINDOW_MILLIS = 2_000L;
  private static final long CHAIN_SUPPRESSION_MILLIS = 5_000L;

  private final Map<UUID, Corpse> corpses = new ConcurrentHashMap<>();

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
