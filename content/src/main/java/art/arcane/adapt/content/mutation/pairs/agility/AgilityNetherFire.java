package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

/** Brimstone's fire as the Agility and Nether pair sets it: the ignite time of the player's Brimstone. */
final class AgilityNetherFire {
  private AgilityNetherFire() {
  }

  /** Brimstone's ignite time for the player, read at level 1 when they have not bought it; 0 without Brimstone. */
  static int igniteTicks(PlayerRef player) {
    Brimstone brimstone = PairAbility.owned(Brimstone.ID, Brimstone.class);
    return brimstone == null ? 0 : brimstone.getIgniteTicks(Math.max(1, brimstone.getActiveLevel(player)));
  }

  /** Sets {@code target} burning for Brimstone's time, credited to {@code player}; fire-immune creatures are skipped. */
  static boolean ignite(PlayerRef player, LivingRef target) {
    int ticks = igniteTicks(player);
    if (ticks <= 0 || target.fireImmune() || target.isDead()) {
      return false;
    }
    target.setFireTicks(Math.max(target.fireTicks(), ticks));
    NetherBurn.markIgnited(target, player);
    return true;
  }
}
