package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;

/** The glow colour closest to an exact colour, by the 16 team colours' RGB values. */
final class NearestGlow {
  private static final GlowColor[] COLORS = {
      GlowColor.BLACK, GlowColor.DARK_BLUE, GlowColor.DARK_GREEN, GlowColor.DARK_AQUA, GlowColor.DARK_RED,
      GlowColor.DARK_PURPLE, GlowColor.GOLD, GlowColor.GRAY, GlowColor.DARK_GRAY, GlowColor.BLUE, GlowColor.GREEN,
      GlowColor.AQUA, GlowColor.RED, GlowColor.LIGHT_PURPLE, GlowColor.YELLOW, GlowColor.WHITE
  };
  private static final int[] PACKED = {
      0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55,
      0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
  };

  private NearestGlow() {
  }

  static GlowColor of(Rgb color) {
    int best = 0;
    long bestDistance = Long.MAX_VALUE;
    for (int index = 0; index < PACKED.length; index++) {
      long red = color.red() - ((PACKED[index] >> 16) & 0xFF);
      long green = color.green() - ((PACKED[index] >> 8) & 0xFF);
      long blue = color.blue() - (PACKED[index] & 0xFF);
      long distance = red * red + green * green + blue * blue;
      if (distance < bestDistance) {
        bestDistance = distance;
        best = index;
      }
    }
    return COLORS[best];
  }
}
