package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A screen effect by id, at {@code strength} from 0 to 1: a HUD overlay that darkens or tints the screen edges like the
 * vanilla vignette, and never touches fog, field of view, lighting or the middle of the screen. It fades in, holds and
 * fades out; {@code holdTicks} below 0 holds until stopped.
 */
@ApiStatus.Experimental
public record ScreenFx(Id effect, float strength, int fadeInTicks, int holdTicks, int fadeOutTicks,
                       @Nullable Rgb color) {
  public ScreenFx {
    Objects.requireNonNull(effect, "effect");
  }

  public static ScreenFx pulse(Id effect, float strength, int ticks) {
    return new ScreenFx(effect, strength, 0, 0, ticks, null);
  }

  public static ScreenFx held(Id effect, float strength) {
    return new ScreenFx(effect, strength, 5, -1, 5, null);
  }

  public ScreenFx color(Rgb tint) {
    return new ScreenFx(effect, strength, fadeInTicks, holdTicks, fadeOutTicks, tint);
  }
}
