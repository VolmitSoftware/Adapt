package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Firework rockets: building the item and launching it as a projectile. Where {@link #available()} is false rocket and
 * launch are null.
 */
@ApiStatus.Experimental
public interface FireworkPort {
  FireworkPort NONE = new FireworkPort() {
  };

  static FireworkPort current() {
    return Engine.port(FireworkPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * A single firework rocket item with flight duration {@code flight} (clamped 0 to 3) and the given bursts; null only
   * where the port is not {@link #available()}.
   */
  default @Nullable ItemRef rocket(int flight, List<Burst> bursts) {
    return null;
  }

  /**
   * Launches {@code rocket} from {@code at} moving at {@code velocity}, credited to {@code shooter} (null for none); it
   * flies straight like a crossbow rocket and explodes with its bursts. Null when the world refused it.
   */
  default @Nullable ProjectileRef launch(Loc at, Vec3 velocity, ItemRef rocket, @Nullable EntityRef shooter) {
    return null;
  }

  /** One explosion of a rocket. */
  record Burst(Shape shape, List<Rgb> colors, List<Rgb> fades, boolean trail, boolean twinkle) {
    public Burst {
      Objects.requireNonNull(shape, "shape");
      colors = List.copyOf(colors);
      fades = List.copyOf(fades);
    }
  }

  enum Shape {
    SMALL_BALL,
    LARGE_BALL,
    STAR,
    BURST,
    CREEPER
  }
}
