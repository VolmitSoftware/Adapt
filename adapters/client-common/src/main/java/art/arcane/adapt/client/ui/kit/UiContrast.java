package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.ui.PngLuma;

/** WCAG contrast arithmetic for ARGB colours, used to keep text and icons readable on the kit's parchment. */
public final class UiContrast {
    /** WCAG AA for normal text. */
    public static final double TEXT = 4.5;
    /** WCAG AA for graphics such as icons and control edges. */
    public static final double GRAPHIC = 3.0;
    /** Relative luminance above which a colour counts as light, so a colour kept apart from it is darkened. */
    private static final double LIGHT = 0.18;

    private UiContrast() {
    }

    public static double luminance(int color) {
        return PngLuma.luminance(color);
    }

    public static double ratio(double first, double second) {
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    public static double ratio(int first, int second) {
        return ratio(luminance(first), luminance(second));
    }

    /** {@code top} blended over the opaque {@code bottom}, as the screen shows it; the result is opaque. */
    public static int over(int top, int bottom) {
        float alpha = (top >>> 24) / 255.0F;
        return UiEase.mix(bottom | 0xFF000000, top | 0xFF000000, alpha);
    }

    /** The opaque neutral grey with relative luminance {@code target} (0 to 1). */
    public static int grey(double target) {
        double clamped = Math.max(0.0, Math.min(1.0, target));
        double channel = clamped <= 0.0031308 ? clamped * 12.92 : 1.055 * Math.pow(clamped, 1.0 / 2.4) - 0.055;
        int value = (int) Math.round(channel * 255.0);
        return 0xFF000000 | value << 16 | value << 8 | value;
    }

    /**
     * A plate to put behind an icon of mean luminance {@code icon} drawn on {@code backdrop}, or 0 when it needs none: art
     * that fades into the paper gets a paper shade moved away from it until it reaches {@link #GRAPHIC}. On light paper
     * art darker than the paper reads through its own outline and gets none; on dark paper every icon is drawn for light
     * paper, so any that comes too close gets one. Unknown luminance (below 0) gets none.
     */
    public static int iconPlate(double icon, int backdrop) {
        double paper = luminance(backdrop);
        if (icon < 0.0 || paper >= LIGHT && icon <= paper || ratio(icon, paper) >= GRAPHIC) {
            return 0;
        }
        return against(UiRamp.page(4), grey(icon), GRAPHIC);
    }

    /**
     * {@code color} moved away from {@code other} until {@code other} reaches {@code minimum} on it, opaque: toward black
     * when {@code other} is light, toward white when it is dark.
     */
    public static int against(int color, int other, double minimum) {
        int target = luminance(other) >= LIGHT ? 0xFF000000 : 0xFFFFFFFF;
        int shade = color | 0xFF000000;
        for (int step = 0; step < 20 && ratio(shade, other) < minimum; step++) {
            shade = UiEase.mix(shade, target, 0.12F);
        }
        return shade;
    }
}
