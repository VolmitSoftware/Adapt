package art.arcane.adapt.api.hold;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** How a hold ended; {@code throwVelocity} is set for {@link Reason#THROWN} only. */
@ApiStatus.Experimental
public record HoldEnd(Hold hold, Reason reason, @Nullable Vec3 throwVelocity) {
  public enum Reason {
    THROWN, DROPPED, BROKE_FREE, TIMED_OUT, HOLDER_GONE, TARGET_GONE
  }
}
