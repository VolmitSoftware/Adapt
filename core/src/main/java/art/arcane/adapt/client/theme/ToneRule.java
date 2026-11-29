package art.arcane.adapt.client.theme;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The one rule that turns the light book's colours into the dark book's: the colour's perceptual lightness (OKLab L) is
 * mirrored, so cream paper becomes a warm near-black of the same hue and dark ink a pale ink, and its chroma is eased so
 * dark paper stays quiet. Mirroring keeps each pair's contrast close to what it was on light paper. The tome's cover
 * leather, metals, cloth and mid accents are art, not paper or ink, and stay as they are ({@link #ART}).
 */
public final class ToneRule {
  /**
   * Light book colours that are art on either paper: leather, gilt and gold, pewter, wine cloth, mid moss and blue, and
   * pure white and black, which are tint bases, glints and shadows.
   */
  public static final Set<Integer> ART = Set.of(
      0xFFFFFF, 0x000000,
      0x24140C, 0x3A2414, 0x56341E, 0x74482A, 0x8F5F3A, 0xAE7E4E,
      0x9C7420, 0xC99A32, 0xE2B648, 0xF2D98A,
      0x4E7A32, 0x86A85E,
      0x4A1410, 0x6E1E1C, 0xB2523F,
      0x3E5F80, 0x7C98B4,
      0x5E5548, 0x857A6A, 0xA69A88, 0xC6BCAA);
  private static final double MIRROR = 1.16;
  private static final double DARKEST = 0.16;
  private static final double LIGHTEST = 0.95;
  private static final double DARK_CHROMA = 0.5;
  private static final double LIGHT_CHROMA = 0.85;
  /** Mirrored lightness from which a colour is ink on dark paper rather than paper. */
  private static final double INK_LIGHTNESS = 0.6;
  /** WCAG AA for text, which every ink keeps on {@link #INK_FLOOR}. */
  private static final double INK_CONTRAST = 4.5;
  private static final double LIFT_STEP = 0.005;
  /** The lightest dark paper an ink is written on: the mirror of the light book's darkest paper. */
  private static final int INK_FLOOR = paperMirror(0xDCC9A0);
  /** WCAG AA for graphics, which a mark keeps on {@link #MARK_FLOOR}. */
  private static final double MARK_CONTRAST = 3.0;
  /** The darkest dark paper a mark sits on: the mirror of the light book's lightest paper. */
  private static final int MARK_FLOOR = paperMirror(0xF6EDD8);
  private static final int MEMO_LIMIT = 4096;
  private static final Map<Integer, Integer> MEMO = new ConcurrentHashMap<>();

  private ToneRule() {
  }

  /** {@code argb} as the current tone draws it: itself in light, {@link #dark(int)} in dark. Alpha is kept. */
  public static int toned(int argb) {
    return PageTone.dark() ? dark(argb) : argb;
  }

  /** {@code argb} in {@code tone}. Alpha is kept. */
  public static int toned(int argb, PageTone tone) {
    return tone == PageTone.DARK ? dark(argb) : argb;
  }

  /**
   * An art colour, such as a skill's tint on a mutation glyph, as the current tone shows it: itself, unless on dark paper
   * it would not reach {@link #MARK_CONTRAST} on the darkest paper, then its mirror. Alpha is kept.
   */
  public static int legible(int argb) {
    return PageTone.dark() && contrast(argb, MARK_FLOOR) < MARK_CONTRAST ? argb & 0xFF000000 | mirror(argb & 0xFFFFFF) : argb;
  }

  /** The dark book's colour for the light book's {@code argb}: art kept, everything else mirrored. Alpha is kept. */
  public static int dark(int argb) {
    int rgb = argb & 0xFFFFFF;
    if (ART.contains(rgb)) {
      return argb;
    }
    Integer known = MEMO.get(rgb);
    if (known == null) {
      known = mirror(rgb);
      if (MEMO.size() >= MEMO_LIMIT) {
        MEMO.clear();
      }
      MEMO.put(rgb, known);
    }
    return argb & 0xFF000000 | known;
  }

  /**
   * The mirror of 0xRRGGBB {@code rgb}: OKLab lightness mirrored, chroma eased, hue kept. A colour that mirrors light is
   * ink on dark paper, and is lifted further where it would not reach {@link #INK_CONTRAST} on the lightest dark paper.
   */
  public static int mirror(int rgb) {
    double[] lab = lab(rgb);
    double lightness = Math.max(DARKEST, Math.min(LIGHTEST, MIRROR - lab[0]));
    if (lightness < INK_LIGHTNESS) {
      return rgb(lightness, lab[1] * DARK_CHROMA, lab[2] * DARK_CHROMA);
    }
    double a = lab[1] * LIGHT_CHROMA;
    double b = lab[2] * LIGHT_CHROMA;
    while (lightness < LIGHTEST && contrast(rgb(lightness, a, b), INK_FLOOR) < INK_CONTRAST) {
      lightness = Math.min(LIGHTEST, lightness + LIFT_STEP);
    }
    return rgb(lightness, a, b);
  }

  private static int paperMirror(int rgb) {
    double[] lab = lab(rgb);
    return rgb(MIRROR - lab[0], lab[1] * DARK_CHROMA, lab[2] * DARK_CHROMA);
  }

  /** WCAG relative luminance of {@code rgb}, 0 to 1. */
  public static double luminance(int rgb) {
    return 0.2126 * linear(rgb >> 16 & 0xFF) + 0.7152 * linear(rgb >> 8 & 0xFF) + 0.0722 * linear(rgb & 0xFF);
  }

  /** The WCAG contrast ratio of two colours; alpha is ignored. */
  public static double contrast(int first, int second) {
    double a = luminance(first);
    double b = luminance(second);
    return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
  }

  /** OKLab L, a and b of 0xRRGGBB {@code rgb}. */
  static double[] lab(int rgb) {
    double red = linear(rgb >> 16 & 0xFF);
    double green = linear(rgb >> 8 & 0xFF);
    double blue = linear(rgb & 0xFF);
    double l = Math.cbrt(0.4122214708 * red + 0.5363325363 * green + 0.0514459929 * blue);
    double m = Math.cbrt(0.2119034982 * red + 0.6806995451 * green + 0.1073969566 * blue);
    double s = Math.cbrt(0.0883024619 * red + 0.2817188376 * green + 0.6299787005 * blue);
    return new double[] {
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
  }

  /** The 0xRRGGBB colour of OKLab {@code lightness}, {@code a}, {@code b}, clipped to sRGB. */
  static int rgb(double lightness, double a, double b) {
    double l = Math.pow(lightness + 0.3963377774 * a + 0.2158037573 * b, 3);
    double m = Math.pow(lightness - 0.1055613458 * a - 0.0638541728 * b, 3);
    double s = Math.pow(lightness - 0.0894841775 * a - 1.2914855480 * b, 3);
    return encode(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s) << 16
        | encode(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s) << 8
        | encode(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s);
  }

  private static double linear(int channel) {
    double value = channel / 255.0;
    return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
  }

  private static int encode(double linear) {
    double value = linear <= 0.0031308 ? linear * 12.92 : 1.055 * Math.pow(linear, 1.0 / 2.4) - 0.055;
    return (int) Math.max(0, Math.min(255, Math.round(value * 255.0)));
  }
}
