package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Silent Step, Shadowmeld, Sneak Speed and Enderveil: after an attack, invisibility returns faster. */
public final class Nightcloak {
  public static final Id ID = Id.adapt("stealth/nightcloak");
  public static final List<Id> MEMBERS = List.of(StealthCore.ID, StealthShadowmeld.ID, StealthSpeed.ID, StealthEnderVeil.ID);

  private Nightcloak() {
  }

  /** The wait before Shadowmeld forms again after the player's own attack broke it, from its usual {@code delay}. */
  static long delay(StealthShadowmeld meld, PlayerRef player, long delay) {
    return meld.mastery(player, ID) && meld.getSkill() instanceof SkillStealth stealth
        ? Math.round(delay / stealth.nightcloakSpeedup()) : delay;
  }
}
