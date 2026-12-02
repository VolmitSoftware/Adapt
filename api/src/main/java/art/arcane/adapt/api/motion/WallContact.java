package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A wall beside the body: its unit normal pointing at the body, and the gap to it in blocks. */
@ApiStatus.Experimental
public record WallContact(Vec3 normal, double distance) {
  public WallContact {
    Objects.requireNonNull(normal, "normal");
  }
}
