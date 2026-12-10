package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Veinminer, Autosmelt, Pickaxe Drop to Inventory and Ore Chisel: Veinminer jumps a stone gap to the
 * next ore of the same vein.
 */
public final class Veinbreaker {
  public static final Id ID = Id.adapt("pickaxes/veinbreaker");
  public static final List<Id> MEMBERS = List.of(PickaxeVeinminer.ID, PickaxeAutosmelt.ID, PickaxeDropToInventory.ID,
      PickaxeChisel.ID);

  private Veinbreaker() {
  }

  /** The blocks of stone {@code player}'s Veinminer jumps between two ores; 0 without the Mastery. */
  static int gap(Adaptation<?> veinminer, PlayerRef player) {
    return veinminer.mastery(player, ID) && veinminer.getSkill() instanceof SkillPickaxes pickaxes ? pickaxes.veinbreakerGap() : 0;
  }
}
