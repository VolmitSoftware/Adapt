package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.value.Id;

/**
 * Draws the running screen effects on the HUD layer as edges that fade inwards, like the vanilla vignette. Nothing
 * covers the middle of the screen, so the world stays readable under any shader pack.
 */
final class ScreenOverlay {
    static final float EDGE_SHARE = 0.75F;
    private static final int MAX_STEPS = 160;
    private static final int VIGNETTE_COLOR = 0x000000;
    private static final int EDGE_TINT_COLOR = 0xB01818;
    private static final int VEIL_COLOR = 0x1A1428;
    private static final float SHALLOW = 0.28F;
    private static final float VIGNETTE_REACH = 0.36F;
    /** The veiled view is a light shade at the very edges; the middle of the screen keeps its full colour. */
    private static final float VEIL_REACH = 0.16F;
    private static final float VEIL_ALPHA = 0.45F;

    private ScreenOverlay() {
    }

    static void draw(UiDraw draw, ScreenEffects effects, long now) {
        for (ScreenEffects.Shown shown : effects.shown(now)) {
            Id effect = shown.effect();
            float intensity = shown.intensity();
            int tint = shown.color();
            if (effect.equals(ScreenClient.VIGNETTE)) {
                edges(draw, or(tint, VIGNETTE_COLOR), intensity * 0.9F, VIGNETTE_REACH);
            } else if (effect.equals(ScreenClient.VEIL)) {
                edges(draw, or(tint, VEIL_COLOR), intensity * VEIL_ALPHA, VEIL_REACH);
            } else if (effect.equals(ScreenClient.EDGE_TINT)) {
                edges(draw, or(tint, EDGE_TINT_COLOR), intensity * 0.7F, SHALLOW);
            } else {
                edges(draw, or(tint, VIGNETTE_COLOR), intensity * 0.7F, SHALLOW);
            }
        }
    }

    private static int or(int tint, int fallback) {
        return tint == FxFrame.NO_COLOR ? fallback : tint;
    }

    /**
     * Thin rows and columns from each edge inwards, at most {@code MAX_STEPS} a side and {@code reach} of the shorter
     * side deep, darkest at the edge and easing to nothing on a squared curve. Rows span the full width and columns the
     * full height, so the corners darken where both meet with no step.
     */
    static void edges(UiDraw draw, int rgb, float alpha, float reach) {
        int width = draw.width();
        int height = draw.height();
        int depth = Math.max(1, Math.round(Math.min(width, height) * reach));
        int step = Math.max(1, (depth + MAX_STEPS - 1) / MAX_STEPS);
        for (int inner = 0; inner < depth; inner += step) {
            int outer = Math.min(depth, inner + step);
            float fall = 1.0F - (inner / (float) depth);
            int color = argb(rgb, alpha * fall * fall * EDGE_SHARE);
            if ((color >>> 24) == 0) {
                break;
            }
            draw.fill(0, inner, width, outer, color);
            draw.fill(0, height - outer, width, height - inner, color);
            draw.fill(inner, 0, outer, height, color);
            draw.fill(width - outer, 0, width - inner, height, color);
        }
    }

    static int argb(int rgb, float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
