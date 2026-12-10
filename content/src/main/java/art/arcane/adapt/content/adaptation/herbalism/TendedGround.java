package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** The Mastery of Growth Aura, Bee Shepherd and Rooted Footing: holding a flower, the aura works where you look. */
public final class TendedGround {
  public static final Id ID = Id.adapt("herbalism/tended_ground");
  public static final List<Id> MEMBERS = List.of(HerbalismGrowthAura.ID, HerbalismBeeShepherd.ID, HerbalismRootedFooting.ID);

  private TendedGround() {
  }

  /** The block a flower holder looks at within reach, else where they stand. */
  static Loc center(Adaptation<?> aura, PlayerRef player) {
    if (!aura.mastery(player, ID) || !HerbalismBeeShepherd.isHoldingFlower(player)) {
      return player.location();
    }
    BlockRef target = player.targetBlock(((SkillHerbalism.Config) aura.getSkill().getConfig()).tendedGroundReach);
    return target == null ? player.location() : target.center();
  }
}
