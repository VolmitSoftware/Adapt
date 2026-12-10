package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Assassinate, Cutpurse, Umbral Recovery and Ghost's Armor: an Assassinate kill hides you and refills the armor. */
public final class KnifeWork {
  public static final Id ID = Id.adapt("stealth/knife_work");
  public static final List<Id> MEMBERS = List.of(StealthAssassinate.ID, StealthCutpurse.ID, StealthUmbralRecovery.ID,
      StealthGhostArmor.ID);

  private KnifeWork() {
  }

  /** Hides the assassin and refills their Ghost's Armor after an Assassinate strike that kills. */
  static void kill(StealthAssassinate assassinate, PlayerRef player) {
    if (!assassinate.mastery(player, ID) || !(assassinate.getSkill() instanceof SkillStealth stealth)) {
      return;
    }
    int ticks = stealth.knifeWorkHideTicks();
    EffectInstance hidden = player.effect(StealthFx.hide());
    if (hidden == null || hidden.durationTicks() < ticks) {
      player.addEffect(EffectInstance.of(StealthFx.hide(), ticks, 0).withParticles(false).withIcon(false));
    }
    for (Adaptation<?> adaptation : stealth.getAdaptations()) {
      if (adaptation instanceof StealthGhostArmor armor) {
        armor.refill(player);
      }
    }
  }
}
