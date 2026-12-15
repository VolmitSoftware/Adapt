package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

/** Effects for an owner given by the caller; an owner the engine did not build draws nothing. */
@ApiStatus.Internal
public interface FxRuntime {
  FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind, PlayerRef cause);

  FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind, PlayerRef cause);

  FxTimeline at(ContentComponent owner, Loc location, FxKind kind, PlayerRef cause);

  FxTimeline follow(ContentComponent owner, EntityRef entity, FxKind kind, PlayerRef cause);

  /** Sends the cue to viewers whose client plays it and runs {@code fallback} for everyone else. */
  void cue(ContentComponent owner, Loc location, FxCue cue, FxPriority priority, FxKind kind, PlayerRef cause,
           Consumer<FxEmitter> fallback);

  void cue(ContentComponent owner, EntityRef entity, FxCue cue, FxPriority priority, FxKind kind, PlayerRef cause,
           Consumer<FxEmitter> fallback);

  /** A cue that follows {@code entity}; inactive when no viewer's client can play it. */
  FxAttach attach(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind, PlayerRef cause);

  /** An optional pose or other enhancement that has no vanilla fallback to coordinate. */
  default FxAttach attachForClients(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind, PlayerRef cause) {
    return FxAttach.NONE;
  }

  /** As {@link #attach}, on {@code player} and sent to their client alone. */
  FxAttach attachOwn(ContentComponent owner, PlayerRef player, FxCue cue, FxKind kind);

  boolean particlesAllowed(ContentComponent owner, FxKind kind, PlayerRef cause);

  boolean soundsAllowed(ContentComponent owner, FxKind kind, PlayerRef cause);

  void sound(ContentComponent owner, PlayerRef viewer, Loc location, Id sound, float volume, float pitch, FxKind kind);

  /** Whether an effect of {@code kind} may use display entities under the server's effects mode. */
  boolean displaysAllowed(FxKind kind);

  /** The short particle shape a display effect at {@code anchor} draws when the effects mode forbids displays. */
  void standIn(ContentComponent owner, Loc anchor, FxKind kind, PlayerRef cause);

  /**
   * Has every client in {@code entity}'s world that can draw it show the entity at {@code scales}, one per tick from
   * now, blended every frame. True when every player there got it, so none sees only the stepped attribute.
   */
  boolean scaleTween(EntityRef entity, float[] scales);
}
