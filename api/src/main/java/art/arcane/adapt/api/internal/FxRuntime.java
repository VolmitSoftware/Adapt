package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

/** Effects for an owner given by the caller; an owner the engine did not build draws nothing. */
@ApiStatus.Internal
public interface FxRuntime {
  FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause);

  FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind, PlayerRef cause);

  FxTimeline at(ContentComponent owner, Loc location, FxKind kind, PlayerRef cause);

  FxTimeline follow(ContentComponent owner, EntityRef entity, FxKind kind, PlayerRef cause);

  boolean particlesAllowed(ContentComponent owner, FxKind kind, PlayerRef cause);

  boolean soundsAllowed(ContentComponent owner, FxKind kind, PlayerRef cause);

  void sound(Adaptation<?> owner, PlayerRef viewer, Loc location, Id sound, float volume, float pitch, FxKind kind);
}
