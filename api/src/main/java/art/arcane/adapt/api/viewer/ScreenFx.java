package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A screen effect by id, at {@code strength} from 0 to 1: a HUD overlay that darkens or tints the screen edges like the
 * vanilla vignette, and never touches fog, field of view, lighting or the middle of the screen. It fades in, holds and
 * fades out; {@code holdTicks} below 0 holds until stopped. A fade-in shorter than {@link #MIN_FADE_IN_TICKS} is raised
 * to it. Within {@link #PULSE_SPACING_TICKS} of a timed effect, the client drops a timed frame of the same id that only
 * repeats it (same colour, no stronger, no longer hold); any other frame takes over from the level shown.
 */
@ApiStatus.Experimental
public record ScreenFx(Id effect, float strength, int fadeInTicks, int holdTicks, int fadeOutTicks,
                       @Nullable Rgb color) {
  public static final int MIN_FADE_IN_TICKS = 3;
  public static final int PULSE_SPACING_TICKS = 10;

  public ScreenFx {
    Objects.requireNonNull(effect, "effect");
    fadeInTicks = Math.max(MIN_FADE_IN_TICKS, fadeInTicks);
  }

  /** A short flash: rises over {@link #MIN_FADE_IN_TICKS}, then fades out over {@code ticks}. */
  public static ScreenFx pulse(Id effect, float strength, int ticks) {
    return new ScreenFx(effect, strength, MIN_FADE_IN_TICKS, 0, ticks, null);
  }

  public static ScreenFx held(Id effect, float strength) {
    return new ScreenFx(effect, strength, 5, -1, 5, null);
  }

  public ScreenFx color(Rgb tint) {
    return new ScreenFx(effect, strength, fadeInTicks, holdTicks, fadeOutTicks, tint);
  }
}
