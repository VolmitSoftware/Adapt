package art.arcane.adapt.api.motion;

import org.jetbrains.annotations.ApiStatus;

import java.util.Map;

/** The level and config numbers of an ability for one player, synced from the server. */
@ApiStatus.Experimental
public record MotionTuning(int level, Map<String, Double> scalars) {
  public MotionTuning {
    scalars = Map.copyOf(scalars);
  }

  public static MotionTuning ofLevel(int level) {
    return new MotionTuning(level, Map.of());
  }

  public double scalar(String name, double fallback) {
    Double value = scalars.get(name);
    return value == null ? fallback : value;
  }
}
