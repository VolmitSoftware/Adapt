package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A particle drawn by the one registered sprite particle. Sprites are {@code textures/particle/<spriteSet>_<n>.png}.
 * {@code sizeStart} and {@code sizeEnd} are in blocks; the size moves linearly between them over the lifetime.
 */
@ApiStatus.Experimental
public record ParticleDefinition(Id id, String spriteSet, Motion motion, int lifetimeTicks, float sizeStart,
                                 float sizeEnd, Tint tint, boolean emissive, ParticleSpec fallback) {
  public enum Motion {
    DRIFT, RISE, FALL, ORBIT, SPARK, RIBBON, DECAL, GLINT,
    /** Lies still in the plane its spawn velocity faces and fades in and out. */
    FLAT,
    /** Lies still with its long axis along its spawn velocity and fades in and out. */
    STREAK
  }

  public enum Tint {
    /** The sprite's own colours. */
    NONE,
    /** The owning skill's colour. */
    SKILL,
    /** The colour of the block the effect is on. */
    BLOCK,
    /** The colour the emitter passes. */
    CALLER
  }

  public ParticleDefinition {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(spriteSet, "spriteSet");
    Objects.requireNonNull(motion, "motion");
    Objects.requireNonNull(tint, "tint");
    Objects.requireNonNull(fallback, "fallback");
    if (lifetimeTicks < 1) {
      throw new IllegalArgumentException("lifetimeTicks must be at least 1");
    }
  }

  /** The value content emits; it resolves to this definition where registered and to the fallback elsewhere. */
  public ParticleSpec spec() {
    return ParticleSpec.of(id);
  }
}
