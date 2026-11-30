package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.adaptation.tragoul.TragoulPreferences;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spots Marrow Armor, or Deathless which absorbs in its place, spending a bone on a hit: a reading taken in a LOWEST
 * handler before either runs, compared in a MONITOR handler after the hit settled.
 */
final class MarrowSpends {
  static final Id BONE = Id.minecraft("bone");

  private final Map<UUID, Reading> readings = new ConcurrentHashMap<>();

  /** The level bones absorb hits at for the player: Marrow Armor's or Deathless's, whichever is higher. */
  static int level(PlayerRef player) {
    return Math.max(level(TragoulMarrowArmor.ID, player), level(Deathless.ID, player));
  }

  static int level(Id parent, PlayerRef player) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(parent).orElse(null);
    if (adaptation == null || !adaptation.isEnabled()) {
      return 0;
    }
    return Mutations.level(adaptation, (Adaptation<?> source) -> source.getActiveLevel(player));
  }

  /** The share of a hit one bone takes off for the player now; 0 without Marrow Armor or Deathless. */
  static double absorbShare(PlayerRef player) {
    double share = 0D;
    TragoulMarrowArmor armor = PairAbility.owned(TragoulMarrowArmor.ID, TragoulMarrowArmor.class);
    int armorLevel = level(TragoulMarrowArmor.ID, player);
    if (armor != null && armorLevel > 0) {
      share = armor.getAbsorbPercent(armorLevel);
    }
    Deathless deathless = PairAbility.owned(Deathless.ID, Deathless.class);
    int deathlessLevel = level(Deathless.ID, player);
    if (deathless != null && deathlessLevel > 0) {
      share = Math.max(share, deathless.getAbsorbPercent(deathlessLevel));
    }
    return share;
  }

  /** Whether the bones Marrow Armor may spend have run out, counting the bone reserve the player keeps. */
  static boolean outOfBones(PlayerRef player) {
    Adaptation<?> owner = level(TragoulMarrowArmor.ID, player) > 0
        ? PairAbility.owned(TragoulMarrowArmor.ID, TragoulMarrowArmor.class)
        : PairAbility.owned(Deathless.ID, Deathless.class);
    int required = owner == null ? 1 : owner.preference(player, TragoulPreferences.BONES).required(1);
    return count(player, BONE) < required;
  }

  /** Takes {@code share} off the hit, as a spent bone does, and returns what it took. */
  static double soften(EntityDamageEvent e, double share) {
    double absorbed = e.damage() * Math.max(0D, Math.min(1D, share));
    e.setDamage(Math.max(0D, e.damage() - absorbed));
    return absorbed;
  }

  static int count(PlayerRef player, Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  void before(PlayerRef player, EntityDamageEvent e) {
    readings.put(player.uuid(), new Reading(e.dispatchId(), count(player, BONE), e.damage()));
  }

  /** The damage a bone spent on this hit took off it, 0 when none was spent. */
  double after(PlayerRef player, EntityDamageEvent e) {
    Reading reading = readings.remove(player.uuid());
    if (reading == null || reading.dispatch() != e.dispatchId() || e.isCancelled()
        || count(player, BONE) >= reading.bones()) {
      return 0D;
    }
    return Math.max(0D, reading.damage() - e.damage());
  }

  void forget(UUID player) {
    readings.remove(player);
  }

  private record Reading(long dispatch, int bones, double damage) {
  }
}
