package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A push on the player's own input: when {@code trigger} is pressed the body gets {@code speed} along the look
 * direction and {@code lift} upward. The tuning scalars {@code speed} and {@code lift} override the numbers here.
 */
@ApiStatus.Experimental
public record ImpulseSpec(Id trigger, double speed, double lift, Where where, int cooldownTicks, int chargeCost,
                          @Nullable Id cue) {
  public enum Where {
    ANYWHERE, GROUND, AIR
  }

  public ImpulseSpec {
    Objects.requireNonNull(trigger, "trigger");
    Objects.requireNonNull(where, "where");
  }
}
