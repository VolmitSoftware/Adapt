package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** An experience orb was added to the world. Read-only. */
@ApiStatus.AvailableSince("1.0.0")
public final class ExperienceOrbSpawnEvent extends AdaptEvent {
  private final ExperienceOrbRef orb;
  private final EntityRef source;

  public ExperienceOrbSpawnEvent(ExperienceOrbRef orb, @Nullable EntityRef source) {
    this.orb = Objects.requireNonNull(orb, "orb");
    this.source = source;
  }

  /** The new orb. */
  public ExperienceOrbRef orb() {
    return orb;
  }

  /** The entity it came from (a killed mob, a bred animal), or null for blocks and unknown sources. */
  public @Nullable EntityRef source() {
    return source;
  }

  /** The orb, same as {@link #orb()}. */
  public ExperienceOrbRef entity() {
    return orb;
  }
}
