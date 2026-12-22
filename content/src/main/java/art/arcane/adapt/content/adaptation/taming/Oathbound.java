package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.TamingDeclarations;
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
  /** Share of the pet's height where its collar sits. */
  static final double COLLAR_HEIGHT = 0.7D;

  private Oathbound() {
  }

  /** Hardens {@code pet} after it took a share of {@code owner}'s hit through Shared Pain; call on the pet's thread. */
  static void guard(Adaptation<?> source, PlayerRef owner, LivingRef pet) {
    if (source instanceof TamingSharedPain && source.mastery(owner, ID) && source.getSkill() instanceof SkillTaming taming
        && taming.oathboundResistanceTicks() > 0) {
      boolean fresh = !pet.hasEffect(RESISTANCE);
      pet.addEffect(EffectInstance.of(RESISTANCE, taming.oathboundResistanceTicks(), taming.oathboundResistanceAmplifier())
          .withParticles(false));
      if (fresh) {
        guardFx(source, owner, pet);
      }
    }
  }

  /** A gold collar that cinches tight on the pet as the Resistance takes hold. */
  private static void guardFx(Adaptation<?> source, PlayerRef owner, LivingRef pet) {
    double collar = pet.height() * COLLAR_HEIGHT;
    Fx.cue(source, pet, new FxCue(TamingDeclarations.CUE_OATH_GUARD, FxArgs.builder().number("lift", collar)
            .number("radius", Math.max(0.2D, pet.width() * 0.55D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.ring(Particles.WAX_ON, Math.max(0.2D, pet.width() * 0.55D), 6, collar)
            .sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.45F, 1.2F));
  }
}
