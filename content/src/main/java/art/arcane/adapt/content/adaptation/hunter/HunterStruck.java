package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Rules shared by the hunter adaptations that answer being struck and by Adrenaline's low-health scaling. */
public final class HunterStruck {
  public static final Id HUNGER = Id.minecraft("hunger");
  public static final Id POISON = Id.minecraft("poison");
  public static final Id REGENERATION = Id.minecraft("regeneration");
  /** The original adaptations that answer being struck, which Blood Frenzy and its siblings replace on mutation. */
  static final List<Id> STRUCK = List.of(HunterStrength.ID, HunterSpeed.ID, HunterRegen.ID, HunterResistance.ID,
      HunterInvis.ID, HunterJumpBoost.ID, HunterLuck.ID);

  private HunterStruck() {
  }

  /** False for a hit a raised shield takes whole: that struck nobody. */
  public static boolean landed(EntityDamageEvent e) {
    double blocked = e.blockedDamage();
    return blocked <= 0D || e.damage() - blocked > 1.0E-4D;
  }

  /** True when the player's hunger reserve or an active hunger effect keeps struck buffs from firing. */
  public static boolean suppressed(Adaptation<?> owner, PlayerRef p) {
    return !owner.preference(p, HunterPreferences.RESERVE).permits(p.foodLevel())
        || (AdaptApi.settings().hungerEffectPausesHunterAdaptations() && p.hasEffect(HUNGER));
  }

  /** True when the player holds Blood Frenzy or any original struck adaptation, enabled and active. */
  public static boolean holdsStruck(PlayerRef player) {
    if (active(BloodFrenzy.ID, player)) {
      return true;
    }
    for (Id id : STRUCK) {
      if (active(id, player)) {
        return true;
      }
    }
    return false;
  }

  private static boolean active(Id id, PlayerRef player) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(id).orElse(null);
    return adaptation != null && adaptation.isEnabled() && adaptation.getActiveLevel(player) > 0;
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
