package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;

final class BreakerFeedback {
  private static final int PARTICLES = 12;
  private static final double SPREAD = 0.25D;
  private static final double SPEED = 0.05D;
  private static final float VOLUME = 0.8F;
  private static final float PITCH = 0.9F;

  private BreakerFeedback() {
  }

  static void play(Adaptation<?> source, GolemContext golem, Loc at, BlockStateRef broken) {
    PlayerRef owner = golem.owner();
    GolemWorkMotion.swing(source, golem, at);
    Fx.cue(source, at, new FxCue(GolemancyDeclarations.CUE_BREAK_WORK, FxArgs.builder().id("block", broken.type())
            .id("sound", broken.breakSound()).entity("golem", golem.golem().uuid()).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .sound(broken.breakSound(), VOLUME, PITCH)
            .particle(Particles.blockCrack(broken), PARTICLES, 0D, 0D, 0D, SPREAD, SPEED));
  }
}
