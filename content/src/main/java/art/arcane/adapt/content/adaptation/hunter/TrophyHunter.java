package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Big Game Hunter, Trophy Skinner and Items Drop to Inventory: Big Game Hunter's bonus damage reaches
 * any mob with enough max health.
 */
public final class TrophyHunter {
  public static final Id ID = Id.adapt("hunter/trophy_hunter");
  public static final List<Id> MEMBERS = List.of(HunterBigGameHunter.ID, HunterTrophySkinner.ID, HunterDropToInventory.ID);

  private TrophyHunter() {
  }

  /** Whether {@code attacker}'s Big Game Hunter treats {@code target} as big game for its max health alone. */
  static boolean quarry(HunterBigGameHunter big, PlayerRef attacker, EntityRef target) {
    return big.mastery(attacker, ID) && target instanceof LivingRef mob && mob.hasAttribute(Attributes.MAX_HEALTH)
        && big.getSkill() instanceof SkillHunter hunter && mob.attributeValue(Attributes.MAX_HEALTH) >= hunter.trophyHunterMaxHealth();
  }
}
