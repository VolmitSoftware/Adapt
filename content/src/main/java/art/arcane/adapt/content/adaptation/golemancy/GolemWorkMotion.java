package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.Loc;

/** A golem's vanilla tool swing and work cue at each job, where clients draw golem work. */
final class GolemWorkMotion {
  private GolemWorkMotion() {
  }

  static void swing(Adaptation<?> source, GolemContext golem, Loc at) {
    if (!LayerPort.current().available()) {
      return;
    }
    golem.golem().swingHand(Hand.MAIN_HAND);
    Fx.cue(source, at, new FxCue(GolemancyDeclarations.CUE_WORK, FxArgs.builder()
            .vector("direction", at.position().subtract(golem.golem().location().position())).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, golem.owner(),
        (FxEmitter ignored) -> {
        });
  }
}
