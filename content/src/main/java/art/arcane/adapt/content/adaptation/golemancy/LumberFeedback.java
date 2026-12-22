package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

final class LumberFeedback {
  private static final float VOLUME = 0.8F;
  private static final float PITCH = 1.0F;

  private LumberFeedback() {
  }

  static void play(Adaptation<?> source, GolemContext golem, Loc at, Kind kind) {
    PlayerRef owner = golem.owner();
    GolemWorkMotion.swing(golem.golem(), at);
    Id sound = switch (kind) {
      case FELL -> Sounds.BLOCK_WOOD_BREAK;
      case FELL_STEM -> Sounds.BLOCK_STEM_BREAK;
      case SWEEP -> Sounds.BLOCK_GRASS_BREAK;
      case PLANT -> Sounds.BLOCK_GRASS_PLACE;
      case PLANT_FUNGUS -> Sounds.BLOCK_FUNGUS_PLACE;
    };
    if (kind == Kind.FELL || kind == Kind.FELL_STEM) {
      splinters(source, golem, at);
    }
    Fx.now(source, at, FxPriority.AMBIENT, FxKind.AESTHETIC, owner).sound(sound, VOLUME, PITCH);
  }

  /** One swing at a log being felled in stages: the vanilla swing and a burst of wood chips. */
  static void chop(Adaptation<?> source, GolemContext golem, Loc at) {
    GolemWorkMotion.swing(golem.golem(), at);
    splinters(source, golem, at);
    Fx.now(source, at, FxPriority.AMBIENT, FxKind.AESTHETIC, golem.owner()).sound(Sounds.BLOCK_WOOD_BREAK, VOLUME, PITCH);
  }

  private static void splinters(Adaptation<?> source, GolemContext golem, Loc at) {
    Fx.cue(source, at, FxCue.of(GolemancyDeclarations.CUE_CHOP), FxPriority.AMBIENT, FxKind.AESTHETIC, golem.owner(),
        (FxEmitter emitter) -> emitter.particle(Particles.dust(Rgb.of(0xBE895A), 0.65F), 3, 0, 0, 0, 0.12, 0.03));
  }

  enum Kind {
    FELL,
    FELL_STEM,
    SWEEP,
    PLANT,
    PLANT_FUNGUS
  }
}
