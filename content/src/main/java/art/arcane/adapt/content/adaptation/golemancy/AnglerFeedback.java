package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

final class AnglerFeedback {
  private static final int CAST_PARTICLES = 4;
  private static final int LINE_TICKS = 600;
  private static final int CATCH_TICKS = 10;
  private static final int CATCH_PARTICLES = 12;
  private static final double SPREAD = 0.3D;
  private static final double SPEED = 0.05D;
  private static final float VOLUME = 0.6F;
  private static final float PITCH = 1.0F;

  private AnglerFeedback() {
  }

  static void play(Adaptation<?> source, GolemContext golem, Loc at, Kind kind) {
    PlayerRef owner = golem.owner();
    LayerPort.current().show(golem.golem(), LayerSpec.of(GolemancyDeclarations.LAYER_FISHING_LINE).value(kind.ordinal())
        .forTicks(kind == Kind.CAST ? LINE_TICKS : CATCH_TICKS));
    Id sound = switch (kind) {
      case CAST -> Sounds.ENTITY_FISHING_BOBBER_THROW;
      case CATCH -> Sounds.ENTITY_FISHING_BOBBER_SPLASH;
    };
    int particles = switch (kind) {
      case CAST -> CAST_PARTICLES;
      case CATCH -> CATCH_PARTICLES;
    };
    Fx.cue(source, at, new FxCue(GolemancyDeclarations.CUE_ANGLER, FxArgs.builder().flag("catch", kind == Kind.CATCH)
            .entity("golem", golem.golem().uuid()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
            .sound(sound, VOLUME, PITCH)
            .particle(Particles.SPLASH, particles, 0D, 0D, 0D, SPREAD, SPEED));
  }

  enum Kind {
    CAST,
    CATCH
  }
}
