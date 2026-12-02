package art.arcane.adapt.api.event;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A skill or adaptation is about to play an effect. Fired on the thread that plays it, before any viewer is reached,
 * and only while a listener is subscribed. Cancelling it draws nothing, so a listener can play its own effect from
 * what the event carries:
 * <ul>
 *   <li>{@link Type#EMITTER}: the emitter handed back draws and plays nothing.</li>
 *   <li>{@link Type#TIMELINE}: the timeline still runs its frames and completion on time, drawing nothing.</li>
 *   <li>{@link Type#CUE}: neither the cue nor its fallback is drawn, for any viewer.</li>
 *   <li>{@link Type#ATTACH}: nothing is sent; the attachment reports {@link FxAttach#cancelled()}, stays
 *   {@link FxAttach#active()} until ended so its caller draws no fallback, and ignores updates.</li>
 *   <li>{@link Type#SOUND}: the sound is not played.</li>
 * </ul>
 * A listener may also give a cue or attachment other {@link #args(FxArgs) arguments}.
 */
@ApiStatus.Experimental
public final class AdaptEffectEvent extends CancellableEvent {
  private final ContentComponent owner;
  private final Type type;
  private final @Nullable Id cue;
  private final @Nullable Loc location;
  private final @Nullable EntityRef entity;
  private final @Nullable PlayerRef cause;
  private final FxKind kind;
  private final @Nullable FxPriority priority;
  private final @Nullable Id sound;
  private final float volume;
  private final float pitch;
  private @Nullable FxArgs args;

  private AdaptEffectEvent(ContentComponent owner, Type type, @Nullable FxCue cue, @Nullable Loc location,
                           @Nullable EntityRef entity, @Nullable PlayerRef cause, FxKind kind,
                           @Nullable FxPriority priority, @Nullable Id sound, float volume, float pitch) {
    this.owner = Objects.requireNonNull(owner, "owner");
    this.type = type;
    this.cue = cue == null ? null : cue.id();
    this.args = cue == null ? null : cue.args();
    this.entity = entity;
    this.location = location != null || entity == null ? location : entity.location();
    this.cause = cause;
    this.kind = kind == null ? FxKind.AESTHETIC : kind;
    this.priority = priority;
    this.sound = sound;
    this.volume = volume;
    this.pitch = pitch;
  }

  /** A one-shot emitter at {@code location}, or at {@code entity} when the location is null. */
  @ApiStatus.Internal
  public static AdaptEffectEvent emitter(ContentComponent owner, @Nullable Loc location, @Nullable EntityRef entity,
                                         FxPriority priority, FxKind kind, @Nullable PlayerRef cause) {
    return new AdaptEffectEvent(owner, Type.EMITTER, null, location, entity, cause, kind, priority, null, 0F, 0F);
  }

  /** A timeline at {@code location}, or following {@code entity}. */
  @ApiStatus.Internal
  public static AdaptEffectEvent timeline(ContentComponent owner, @Nullable Loc location, @Nullable EntityRef entity,
                                          FxKind kind, @Nullable PlayerRef cause) {
    return new AdaptEffectEvent(owner, Type.TIMELINE, null, location, entity, cause, kind, null, null, 0F, 0F);
  }

  /** A cue at {@code location}, or at {@code entity}. */
  @ApiStatus.Internal
  public static AdaptEffectEvent cue(ContentComponent owner, @Nullable Loc location, @Nullable EntityRef entity,
                                     FxCue cue, FxPriority priority, FxKind kind, @Nullable PlayerRef cause) {
    return new AdaptEffectEvent(owner, Type.CUE, Objects.requireNonNull(cue, "cue"), location, entity, cause, kind,
        priority, null, 0F, 0F);
  }

  /** A cue that follows {@code entity}. */
  @ApiStatus.Internal
  public static AdaptEffectEvent attach(ContentComponent owner, EntityRef entity, FxCue cue, FxKind kind,
                                        @Nullable PlayerRef cause) {
    return new AdaptEffectEvent(owner, Type.ATTACH, Objects.requireNonNull(cue, "cue"), null, entity, cause, kind,
        FxPriority.GAMEPLAY, null, 0F, 0F);
  }

  /** A sound at {@code location}; {@code cause} is the viewer when it plays for one player alone. */
  @ApiStatus.Internal
  public static AdaptEffectEvent sound(ContentComponent owner, Loc location, Id sound, float volume, float pitch,
                                       FxKind kind, @Nullable PlayerRef cause) {
    return new AdaptEffectEvent(owner, Type.SOUND, null, location, null, cause, kind, FxPriority.GAMEPLAY,
        Objects.requireNonNull(sound, "sound"), volume, pitch);
  }

  /** The skill or adaptation that plays the effect. */
  public ContentComponent owner() {
    return owner;
  }

  /** What is played. */
  public Type type() {
    return type;
  }

  /** The cue's id for a cue or attachment, else null. */
  public @Nullable Id cue() {
    return cue;
  }

  /** The cue's arguments for a cue or attachment, else null. */
  public @Nullable FxArgs args() {
    return args;
  }

  /**
   * Replaces the arguments of a cue or attachment; the cue and, for a cue, its fallback run as usual.
   *
   * @throws IllegalStateException for any other type
   */
  public void args(FxArgs args) {
    if (type != Type.CUE && type != Type.ATTACH) {
      throw new IllegalStateException("Only a cue or attachment takes arguments, not " + type);
    }
    this.args = Objects.requireNonNull(args, "args");
  }

  /** Where the effect is anchored; for one on an entity, where the entity is now. Null for an entity out of reach. */
  public @Nullable Loc location() {
    return location;
  }

  /** The entity the effect is anchored on or follows, else null. */
  public @Nullable EntityRef entity() {
    return entity;
  }

  /** The player whose ability makes the effect, or null. */
  public @Nullable PlayerRef cause() {
    return cause;
  }

  /** What the effect is for. */
  public FxKind kind() {
    return kind;
  }

  /** The budget class it is drawn under; null for a timeline, which sets its own later. */
  public @Nullable FxPriority priority() {
    return priority;
  }

  /** The sound for {@link Type#SOUND}, else null. */
  public @Nullable Id sound() {
    return sound;
  }

  /** The sound's volume; 0 for other types. */
  public float volume() {
    return volume;
  }

  /** The sound's pitch; 0 for other types. */
  public float pitch() {
    return pitch;
  }

  /** The shape of effect an {@link AdaptEffectEvent} reports. A {@code switch} over it needs a default branch. */
  public enum Type {
    /** One-shot particles and sounds at a point. */
    EMITTER,
    /** An effect drawn over several ticks. */
    TIMELINE,
    /** A named cue, with a fallback for viewers whose client cannot play it. */
    CUE,
    /** A named cue that follows an entity until ended. */
    ATTACH,
    /** A single sound. */
    SOUND
  }
}
