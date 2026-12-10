package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Hungry Shield, Herbalist's Hippo and Herbalist's Luck: a Hippo meal that runs past full gives a few
 * seconds of Resistance.
 */
public final class ForagersTable {
  public static final Id ID = Id.adapt("herbalism/foragers_table");
  public static final List<Id> MEMBERS = List.of(HerbalismHungryShield.ID, HerbalismHungryHippo.ID, HerbalismLuck.ID);
  private static final Id RESISTANCE = Id.minecraft("resistance");

  private ForagersTable() {
  }

  /** Gives Resistance I when a Hippo meal had {@code overflow} food more than the bar could hold. */
  static void sate(HerbalismHungryHippo hippo, PlayerRef player, int overflow) {
    if (overflow <= 0 || !hippo.mastery(player, ID)) {
      return;
    }
    double seconds = ((SkillHerbalism.Config) hippo.getSkill().getConfig()).foragersTableResistanceSeconds;
    int ticks = (int) Math.round(seconds * 20D);
    if (ticks > 0) {
      player.addEffect(EffectInstance.of(RESISTANCE, ticks, 0));
    }
  }
}
