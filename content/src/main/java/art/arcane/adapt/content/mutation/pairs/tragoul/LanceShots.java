package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLances;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The parts of a Corpse Lance the pair lances share: Corpse Lances' working level (lent by Plague Nova when it stands
 * in), its reach and damage, and the target search around the corpse.
 */
final class LanceShots {
  private static final double HARD_MAX_RANGE = 32D;
  private static final double UNARMORED_MULTIPLIER = 3D;
  private static final int MAX_CANDIDATES = 32;

  private LanceShots() {
  }

  /** The working level of an original adaptation {@code id} for the player, lent by an upgrade when one stands in. */
  static int level(PlayerRef player, Id id) {
    Adaptation<?> adaptation = PairAbility.owned(id, Adaptation.class);
    if (adaptation == null || !adaptation.isEnabled()) {
      return 0;
    }
    return Mutations.level(adaptation, (Adaptation<?> held) -> held.getActiveLevel(player));
  }

  static int lanceLevel(PlayerRef player) {
    return level(player, TragoulLance.ID);
  }

  /** How far a lance of Corpse Lances at {@code lanceLevel} reaches from the corpse. */
  static double range(int lanceLevel) {
    return Math.max(1D, Math.min(HARD_MAX_RANGE, 5D + (4D * lanceLevel)));
  }

  /**
   * The killing blow's damage up to the victim's max health, tripled while the player wears no armor and capped as
   * Corpse Lances caps its own lance; 0 without one.
   */
  static double damage(PlayerRef player, EntityDeathEvent death) {
    TragoulLance lance = PairAbility.owned(TragoulLance.ID, TragoulLance.class);
    if (lance == null) {
      return 0D;
    }
    double killing = TragoulLances.killingBlow(death.entity(), death.entity().lastDamage());
    return Math.min(lance.getMaxLanceDamage(), Armor.isArmored(player) ? killing : killing * UNARMORED_MULTIPLIER);
  }

  /** The nearest mob around {@code from} the player may strike that passes {@code accept}, or null. */
  static @Nullable LivingRef nearest(Adaptation<?> owner, PlayerRef player, LivingRef corpse, Loc from, double range,
                                     Predicate<LivingRef> accept) {
    LivingRef best = null;
    double bestSquared = range * range;
    int examined = 0;
    for (EntityRef entity : from.world().nearbyEntities(from.position(), range, range, range)) {
      if (examined++ >= MAX_CANDIDATES) {
        break;
      }
      if (!(entity instanceof LivingRef living) || !lanceable(owner, player, corpse, living) || !accept.test(living)) {
        continue;
      }
      double squared = from.distanceSquared(living.location());
      if (squared <= bestSquared) {
        best = living;
        bestSquared = squared;
      }
    }
    return best;
  }

  /** Whether a lance from {@code corpse} may strike {@code living}. */
  static boolean lanceable(Adaptation<?> owner, PlayerRef player, LivingRef corpse, LivingRef living) {
    return living.isValid() && !living.isDead() && !living.uuid().equals(player.uuid())
        && !living.uuid().equals(corpse.uuid()) && AdaptationDamageTargets.allows(living, false)
        && owner.canDamageTarget(player, living);
  }
}
