package art.arcane.adapt.engine.bridge;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.internal.FxRuntime;
import art.arcane.adapt.engine.fx.Fx;
import art.arcane.adapt.engine.fx.FxTimeline;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** {@link FxRuntime} over the engine's {@link Fx} and {@link FxTimeline}. */
final class FxBridge implements FxRuntime {
  @Override
  public FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause) {
    return Fx.now(owner, location, priority, kind, cause);
  }

  @Override
  public FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind, PlayerRef cause) {
    return Fx.now(owner, entity, priority, kind, cause);
  }

  @Override
  public art.arcane.adapt.api.fx.FxTimeline at(ContentComponent owner, Loc location, FxKind kind, PlayerRef cause) {
    return FxTimeline.at(owner, location, kind, cause);
  }

  @Override
  public art.arcane.adapt.api.fx.FxTimeline follow(ContentComponent owner, EntityRef entity, FxKind kind, PlayerRef cause) {
    return FxTimeline.follow(owner, entity, kind, cause);
  }

  @Override
  public boolean particlesAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    return owner != null && Fx.particlesAllowed(owner, kind, cause);
  }

  @Override
  public boolean soundsAllowed(ContentComponent owner, FxKind kind, PlayerRef cause) {
    return owner != null && Fx.soundsAllowed(owner, kind, cause);
  }

  @Override
  public void sound(Adaptation<?> owner, PlayerRef viewer, Loc location, Id sound,
                    float volume, float pitch, FxKind kind) {
    Fx.sound(owner, viewer, location, sound, volume, pitch, kind);
  }
}
