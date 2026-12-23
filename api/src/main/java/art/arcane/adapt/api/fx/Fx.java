package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * One-shot effects owned by a skill or adaptation. The owner's particle and sound settings and its skill's colour
 * apply. Inside a component, prefer its {@code fx(...)} helpers.
 */
@ApiStatus.Experimental
public final class Fx {
  private Fx() {
  }

  /** An {@link FxKind#AESTHETIC} emitter with no causing player; prefer the overload that states the kind. */
  public static FxEmitter now(ContentComponent owner, Loc location, FxPriority priority) {
    return now(owner, location, priority, FxKind.AESTHETIC, null);
  }

  /** An {@link FxKind#AESTHETIC} emitter with no causing player; prefer the overload that states the kind. */
  public static FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority) {
    return now(owner, entity, priority, FxKind.AESTHETIC, null);
  }

  /**
   * An emitter anchored at {@code location}. {@code cause} is the player whose ability makes the effect; their
   * aesthetic-effects preference decides whether an {@link FxKind#AESTHETIC} effect is drawn at all. A null cause
   * leaves only the server's switches. The emitter draws nothing when the effect is turned off.
   */
  public static FxEmitter now(ContentComponent owner, Loc location, FxPriority priority, FxKind kind,
                              @Nullable PlayerRef cause) {
    return Engine.bridge().fx().now(owner, location, priority, kind, cause);
  }

  /** As {@link #now(ContentComponent, Loc, FxPriority, FxKind, PlayerRef)}, anchored at {@code entity}'s position now. */
  public static FxEmitter now(ContentComponent owner, EntityRef entity, FxPriority priority, FxKind kind,
                              @Nullable PlayerRef cause) {
    return Engine.bridge().fx().now(owner, entity, priority, kind, cause);
  }

  /**
   * Plays a named cue at {@code location}. A viewer whose client knows the cue gets it as one unit; for every other
   * viewer {@code fallback} draws on an ordinary emitter, which is all a platform without cues ever does.
   */
  public static void cue(ContentComponent owner, Loc location, FxCue cue, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Engine.bridge().fx().cue(owner, location, cue, priority, kind, cause, fallback);
  }

  /** As {@link #cue(ContentComponent, Loc, FxCue, FxPriority, FxKind, PlayerRef, Consumer)}, at {@code entity}. */
  public static void cue(ContentComponent owner, EntityRef entity, FxCue cue, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Engine.bridge().fx().cue(owner, entity, cue, priority, kind, cause, fallback);
  }

  /**
   * Starts a cue that follows {@code entity} until ended: a trail, aura, tether or hold. When the result is not
   * {@link FxAttach#active()}, some viewer's client cannot play it and the caller runs its own timeline for everyone.
   */
  public static FxAttach attach(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind,
                                @Nullable PlayerRef cause) {
    return Engine.bridge().fx().attach(owner, entity, cue, kind, cause);
  }

  /** Adds an optional attachment for compatible viewers, including on mixed servers. Other clients see vanilla. */
  public static FxAttach attachForClients(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind,
                                          @Nullable PlayerRef cause) {
    return Engine.bridge().fx().attachForClients(owner, entity, cue, kind, cause);
  }

  /** As {@link #attach}, on {@code player} and played by their own client alone: a sight no one else should see. */
  public static FxAttach attachOwn(ContentComponent owner, PlayerRef player, FxCue cue, FxKind kind) {
    return Engine.bridge().fx().attachOwn(owner, player, cue, kind);
  }

  /**
   * Whether an effect of {@code kind} that {@code owner} makes for {@code cause} may draw particles; for effects that
   * go straight to the platform, which an emitter applies by itself. Always true for {@link FxKind#FUNCTIONAL}.
   */
  public static boolean particlesAllowed(ContentComponent owner, FxKind kind, @Nullable PlayerRef cause) {
    return Engine.bridge().fx().particlesAllowed(owner, kind, cause);
  }

  /** As {@link #particlesAllowed}, for sounds. */
  public static boolean soundsAllowed(ContentComponent owner, FxKind kind, @Nullable PlayerRef cause) {
    return Engine.bridge().fx().soundsAllowed(owner, kind, cause);
  }

  /** Whether an effect of {@code kind} may use display entities under the server's effects mode. */
  static boolean displaysAllowed(FxKind kind) {
    return Engine.bridge().fx().displaysAllowed(kind);
  }

  /** The short particle shape a display effect at {@code anchor} draws instead when displays are not allowed. */
  static void standIn(ContentComponent owner, Loc anchor, FxKind kind, @Nullable PlayerRef cause) {
    Engine.bridge().fx().standIn(owner, anchor, kind, cause);
  }

  /** An {@link FxKind#AESTHETIC} sound for the viewer alone; prefer the overload that states the kind. */
  public static void sound(ContentComponent owner, PlayerRef viewer, Loc location, Id sound, float volume,
                           float pitch) {
    sound(owner, viewer, location, sound, volume, pitch, FxKind.AESTHETIC);
  }

  /**
   * Plays {@code sound} for {@code viewer} alone at {@code location}, where Adapt last saw the viewer; for a player
   * who has just teleported, whom an emitter at the new location would miss. The viewer is the causing player.
   */
  public static void sound(ContentComponent owner, PlayerRef viewer, Loc location, Id sound, float volume,
                           float pitch, FxKind kind) {
    Engine.bridge().fx().sound(owner, viewer, location, sound, volume, pitch, kind);
  }
}
