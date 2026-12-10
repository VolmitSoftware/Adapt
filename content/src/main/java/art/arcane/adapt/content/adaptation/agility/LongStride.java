package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Wind Up, Marathoner, Armor-Up and Featherfoot: Wind Up's built-up speed and Armor-Up's plating
 * outlast a stopped sprint for a while.
 */
public final class LongStride {
  public static final Id ID = Id.adapt("agility/long_stride");
  public static final List<Id> MEMBERS = List.of(AgilityWindUp.ID, AgilityMarathoner.ID, AgilityArmorUp.ID,
      AgilityFeatherfoot.ID);

  private LongStride() {
  }

  /** Milliseconds {@code player}'s run outlasts a stopped sprint; 0 without the Mastery. */
  static long hold(Adaptation<?> source, PlayerRef player) {
    return source.mastery(player, ID) && source.getSkill() instanceof SkillAgility agility
        ? Math.max(0L, agility.getLongStrideMillis()) : 0L;
  }
}
