package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Multi-Armor, Chains of Mephistopheles, Craftable Saddle, Craftable Horse Armor and Phalanx Crafter:
 * while the rider holds a raised shield, the mount takes less damage.
 */
public final class Armorer {
  public static final Id ID = Id.adapt("blocking/armorer");
  public static final List<Id> MEMBERS = List.of(BlockingMultiArmor.ID, BlockingChainArmorer.ID, BlockingSaddlecrafter.ID,
      BlockingHorseArmorer.ID, BlockingPhalanxCrafter.ID);

  private Armorer() {
  }

  /** The share of damage {@code mount} no longer takes: 0 unless a rider who bought Armorer holds a raised shield. */
  static double reduction(BlockingHorseArmorer armorer, EntityRef mount) {
    for (EntityRef passenger : mount.passengers()) {
      if (passenger instanceof PlayerRef rider && rider.isBlocking() && armorer.mastery(rider, ID)) {
        return Math.min(1D, Math.max(0D, armorer.getConfig().masteryArmorerReduction));
      }
    }
    return 0D;
  }
}
