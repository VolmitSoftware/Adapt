package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.golem.overseer.GolemSignal;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;

final class OverseerFeedback {
  private static final float CHIME_VOLUME = 0.8F;
  private static final float CYCLE_VOLUME = 0.4F;
  private static final float CYCLE_PITCH = 1.6F;
  private static final float REFUSED_VOLUME = 0.3F;
  private static final float REFUSED_PITCH = 0.6F;
  private static final double PULSE_RADIUS = 0.8D;
  private static final int PULSE_PANELS = 12;
  private static final int PULSE_TICKS = 6;
  private static final double PULSE_LIFT = 0.5D;

  private OverseerFeedback() {
  }

  static void cycled(Adaptation<?> source, PlayerRef owner) {
    Fx.now(source, owner, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, owner).only(owner).sound(Sounds.UI_BUTTON_CLICK, CYCLE_VOLUME, CYCLE_PITCH);
  }

  static void refused(Adaptation<?> source, PlayerRef owner) {
    Fx.now(source, owner, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, owner).only(owner).sound(Sounds.UI_BUTTON_CLICK, REFUSED_VOLUME, REFUSED_PITCH);
  }

  static void sent(Adaptation<?> source, PlayerRef owner, GolemSignal signal) {
    Fx.now(source, owner, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, owner).only(owner).sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, CHIME_VOLUME, pitch(signal));
  }

  static void pulse(Adaptation<?> source, PlayerRef owner, EntityRef golem) {
    Fx.cue(source, golem, new FxCue(GolemancyDeclarations.CUE_COMMAND, FxArgs.builder().entity("from", owner.uuid()).build()),
        FxPriority.AMBIENT, FxKind.FUNCTIONAL, owner, (FxEmitter emitter) -> {
          if (emitter.viewerCount() > 0) {
            GolemRigs.wave(source, golem.location(), golem.height() * PULSE_LIFT, GolemRigs.ANIMUS_GLASS, PULSE_PANELS,
                PULSE_RADIUS * 1.5D, PULSE_RADIUS * 0.5D, PULSE_TICKS, FxKind.FUNCTIONAL, owner, DisplayRig::fallbackViewer);
          }
        });
  }

  static float pitch(GolemSignal signal) {
    return switch (signal) {
      case FOLLOW -> 1.0F;
      case HOLD -> 0.8F;
      case HOME -> 1.2F;
      case WORK -> 1.4F;
      case SIC -> 0.6F;
    };
  }
}
