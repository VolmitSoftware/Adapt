package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Harvest &amp; Replant, Seed Sower, Hoe Drop to Inventory and Compost Cascade: a replant sweep makes Seed
 * Sower ready again, and the cascade reaches farther.
 */
public final class FieldHand {
  public static final Id ID = Id.adapt("herbalism/field_hand");
  public static final List<Id> MEMBERS = List.of(HerbalismReplant.ID, HerbalismSeedSower.ID, HerbalismDropToInventory.ID,
      HerbalismCompostCascade.ID);

  private FieldHand() {
  }

  /** After a replant sweep of {@code replant} by {@code player}: with the Mastery, Seed Sower is ready again. */
  static void swept(Adaptation<?> replant, PlayerRef player) {
    if (replant.mastery(player, ID)
        && AdaptApi.content().adaptation(HerbalismSeedSower.ID).orElse(null) instanceof HerbalismSeedSower sower) {
      sower.ready(player);
    }
  }

  /** Blocks the Mastery adds to Compost Cascade's radius for the player. */
  static double cascadeReach(Adaptation<?> cascade, PlayerRef player) {
    return cascade.mastery(player, ID) ? ((SkillHerbalism.Config) cascade.getSkill().getConfig()).fieldHandCascadeReach : 0D;
  }
}
