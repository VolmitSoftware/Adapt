package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Tunnel Bore, Deep Core, Obsidian Rush and Stone Skin: the deepslate and obsidian speed boosts last
 * longer.
 */
public final class Borer {
  public static final Id ID = Id.adapt("pickaxes/borer");
  public static final List<Id> MEMBERS = List.of(PickaxeTunnelBore.ID, PickaxeDeepCore.ID, PickaxeObsidianRush.ID,
      PickaxeStoneSkin.ID);
  public static final List<Id> CARRIERS = List.of(PickaxeDeepCore.ID, PickaxeObsidianRush.ID);

  private Borer() {
  }

  /** The ticks a boost of {@code source} lasts for {@code player}: {@code ticks}, plus the Mastery's bonus. */
  static int duration(Adaptation<?> source, PlayerRef player, int ticks) {
    return source.mastery(player, ID) && source.getSkill() instanceof SkillPickaxes pickaxes ? ticks + pickaxes.borerBonusTicks() : ticks;
  }
}
