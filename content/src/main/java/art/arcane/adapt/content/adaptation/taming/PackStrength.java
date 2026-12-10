package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Tame Health, Tame Damage, Tame Regeneration and Pack Leader Aura: the leader aura passes from pet to
 * pet within reach of each other.
 */
public final class PackStrength {
  public static final Id ID = Id.adapt("taming/pack_strength");
  public static final List<Id> MEMBERS = List.of(TamingHealthBoost.ID, TamingDamage.ID, TamingHealthRegeneration.ID,
      TamingPackLeaderAura.ID);

  private PackStrength() {
  }

  /** The squared blocks the aura of {@code owner} passes between two pets across; 0 without the Mastery. */
  static double reachSquared(Adaptation<?> source, PlayerRef owner) {
    if (!source.mastery(owner, ID) || !(source.getSkill() instanceof SkillTaming taming)) {
      return 0D;
    }
    double reach = Math.max(0D, taming.packStrengthReach());
    return reach * reach;
  }
}
