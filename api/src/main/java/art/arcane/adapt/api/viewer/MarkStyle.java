package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** How a mark is drawn: exact colour, opacity from 0 to 1, line width in pixels, filled faces, seen through walls. */
@ApiStatus.Experimental
public record MarkStyle(Rgb color, float alpha, float width, boolean filled, boolean throughWalls) {
  public MarkStyle {
    Objects.requireNonNull(color, "color");
  }

  public static MarkStyle outline(Rgb color) {
    return new MarkStyle(color, 1.0F, 2.0F, false, false);
  }

  public MarkStyle filled(float fillAlpha) {
    return new MarkStyle(color, fillAlpha, width, true, throughWalls);
  }

  public MarkStyle seenThroughWalls() {
    return new MarkStyle(color, alpha, width, filled, true);
  }
}
