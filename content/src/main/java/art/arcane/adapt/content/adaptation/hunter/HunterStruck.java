package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Rules shared by the hunter adaptations that answer being struck and by Adrenaline's low-health scaling. */
public final class HunterStruck {
  public static final Id HUNGER = Id.minecraft("hunger");
  public static final Id POISON = Id.minecraft("poison");
  public static final Id REGENERATION = Id.minecraft("regeneration");

  private HunterStruck() {
  }

  /**
   * True when the player's hunger reserve or an active hunger effect keeps struck buffs from firing. The reserve does
   * not apply once the skill is masterworked, since its boons then cost no hunger.
   */
  public static boolean suppressed(Adaptation<?> owner, PlayerRef p) {
    return (!owner.masterworked(p) && !owner.preference(p, HunterPreferences.RESERVE).permits(p.foodLevel()))
        || (AdaptApi.settings().hungerEffectPausesHunterAdaptations() && p.hasEffect(HUNGER));
  }

  /** The level a Struck boon fires at: the active level plus the player's Bloodrush stacks, 0 when not active. */
  public static int raised(Adaptation<?> owner, PlayerRef p, int level) {
    return level > 0 && owner.getSkill() instanceof SkillHunter hunter ? level + hunter.bloodrush(p) : level;
  }

  /** The share of {@code maxBonus} earned at {@code healthFraction}: all of it near death, none at full health. */
  public static double lowHealthBonus(double maxBonus, double healthFraction) {
    return healthFraction >= 1D ? 0D : maxBonus * (1D - healthFraction);
  }

  /** The effect amplifier for a level-scaled buff: level 1 gives effect level I. */
  public static int amplifier(int level) {
    return Math.max(0, level - 1);
  }

  /** The effect level (I-based) a penalty of {@code base - level} applies, as shown on the stat card. */
  public static int penaltyLevel(int base, int level) {
    return Math.max(0, base - level) + 1;
  }

  public static boolean canRegenerate(PlayerRef p, boolean stackBuff) {
    return stackBuff || !p.hasEffect(REGENERATION);
  }

  public static boolean regenerate(SimpleAdaptation<?> owner, PlayerRef p, int amplifier, int durationTicks, boolean stackBuff) {
    return canRegenerate(p, stackBuff) && owner.addPotionStacksNow(p, REGENERATION, amplifier, durationTicks, stackBuff);
  }
}
