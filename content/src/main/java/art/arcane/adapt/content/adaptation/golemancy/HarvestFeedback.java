package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

final class HarvestFeedback {
  private static final int BONE_MEAL_PARTICLES = 15;
  private static final float VOLUME = 0.8F;
  private static final float PITCH = 1.0F;

  private HarvestFeedback() {
  }

  static void play(Adaptation<?> source, GolemContext golem, Loc at, Kind kind) {
    PlayerRef owner = golem.owner();
    GolemWorkMotion.swing(golem.golem(), at);
    Id sound = switch (kind) {
      case HARVEST -> Sounds.BLOCK_CROP_BREAK;
      case PICK -> Sounds.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES;
      case PLANT -> Sounds.ITEM_CROP_PLANT;
      case TILL -> Sounds.ITEM_HOE_TILL;
      case TEND -> Sounds.ITEM_BONE_MEAL_USE;
    };
    if (kind == Kind.HARVEST || kind == Kind.PICK) {
      Fx.cue(source, at, FxCue.of(GolemancyDeclarations.CUE_HARVEST), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
          fx -> fx.particle(Particles.COMPOSTER, 2, 0, 0.12, 0, 0.06, 0.02));
    }
    if (kind == Kind.TEND && Fx.particlesAllowed(source, FxKind.AESTHETIC, owner)) {
      AdaptApi.platform().fx().boneMealParticles(at.world(), at.blockPos(), BONE_MEAL_PARTICLES);
    }
    Fx.now(source, at, FxPriority.AMBIENT, FxKind.AESTHETIC, owner).sound(sound, VOLUME, PITCH);
  }

  enum Kind {
    HARVEST,
    PICK,
    PLANT,
    TILL,
    TEND
  }
}
