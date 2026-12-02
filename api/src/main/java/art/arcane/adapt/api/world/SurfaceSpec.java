package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * What is solid underfoot for one player: the top of a fluid within {@code reach} blocks of them, or the cells added
 * to the surface. {@code durationTicks} 0 means until ended.
 */
@ApiStatus.Experimental
public record SurfaceSpec(Id key, Medium medium, double reach, int durationTicks) {
  public enum Medium {
    WATER, LAVA, POWDER_SNOW, CELLS
  }

  public SurfaceSpec {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(medium, "medium");
  }
}
