package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The Mastery of Blood Trail, Snare Line and Predator Focus: the hit that opens a ramp on a mob your snare holds lands
 * at the full Predator Focus ramp.
 */
public final class Stalker {
  public static final Id ID = Id.adapt("hunter/stalker");
  public static final List<Id> MEMBERS = List.of(HunterBloodTrail.ID, HunterSnareLine.ID, HunterPredatorFocus.ID);
  private static final String ROOT = "root";
  private static final List<Id> SNARE_OWNERS = List.of(HunterSnareLine.ID, StalkersTrail.ID);
  private static final Id FOX_BITE = Id.minecraft("entity.fox.bite");

  private Stalker() {
  }

  /** Whether {@code player}'s opening hit on {@code target} pounces at the full ramp, because a snare roots it. */
  static boolean pounces(HunterPredatorFocus focus, PlayerRef player, EntityRef target) {
    if (!focus.mastery(player, ID) || !(target instanceof LivingRef mob)) {
      return false;
    }
    for (Id owner : SNARE_OWNERS) {
      if (mob.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(owner.toString(), ROOT)) != null) {
        return true;
      }
    }
    return false;
  }

  /** Three claw rakes torn across the snared mob on the side the hunter struck from. */
  static void pounceFx(Adaptation<?> source, PlayerRef player, LivingRef target) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 toward = player.location().position().subtract(target.location().position());
    Fx.cue(source, target, new FxCue(HunterFidelity.CUE_STALKER_POUNCE, FxArgs.builder()
            .vector("contact", contact.position()).vector("direction", new Vec3(toward.x(), 0D, toward.z())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 4, 0D, target.height() * FxAnchors.CONTACT_HEIGHT, 0D, 0.2D, 0D)
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 3, 0.2D, 0.9F)
            .sound(FOX_BITE, 0.75F, 0.9F));
  }
}
