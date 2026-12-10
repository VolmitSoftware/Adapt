package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Shared Pain, Guardian Instinct and Last Breath: a pet that takes its share of the owner's hit gains
 * Resistance for a moment.
 */
public final class Oathbound {
  public static final Id ID = Id.adapt("taming/oathbound");
  public static final List<Id> MEMBERS = List.of(TamingSharedPain.ID, TamingGuardianInstinct.ID, TamingLastBreath.ID);
  private static final Id RESISTANCE = Id.minecraft("resistance");

  private Oathbound() {
  }

  /** Hardens {@code pet} after it took a share of {@code owner}'s hit through Shared Pain; call on the pet's thread. */
  static void guard(Adaptation<?> source, PlayerRef owner, LivingRef pet) {
    if (source instanceof TamingSharedPain && source.mastery(owner, ID) && source.getSkill() instanceof SkillTaming taming
        && taming.oathboundResistanceTicks() > 0) {
      pet.addEffect(EffectInstance.of(RESISTANCE, taming.oathboundResistanceTicks(), taming.oathboundResistanceAmplifier())
          .withParticles(false));
    }
  }
}
