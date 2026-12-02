package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.client.fx.cues.DiscoveryHud;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.wave.WaveClient;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.value.Id;

/**
 * Screen effects as plain HUD overlays drawn like the vanilla vignette: darkened or tinted screen edges, never a world
 * tint, fog, field of view or lighting change. The fx channel hands screen frames to {@link #accept(FxFrame)}.
 */
public final class ScreenClient {
    public static final Id VIGNETTE = Id.adapt("screen/vignette");
    public static final Id EDGE_TINT = Id.adapt("screen/edge_tint");
    /** The veiled view: deep shade edges, shown while this client's player holds the veil effect. */
    public static final Id VEIL = Id.adapt("screen/veil");
    static final int VEIL_FADE_IN_TICKS = 10;
    static final int VEIL_FADE_OUT_TICKS = 14;

    private static final ScreenEffects EFFECTS = new ScreenEffects();

    private ScreenClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        EFFECTS.clear();
    }

    /** Takes a screen frame; false for any other frame. */
    public static boolean accept(FxFrame frame) {
        if (!(frame instanceof FxFrame.ScreenFx) && !(frame instanceof FxFrame.ScreenFxStop)) {
            return false;
        }
        WaveClient.syncLevel();
        if (frame instanceof FxFrame.ScreenFx effect) {
            EFFECTS.start(effect, System.currentTimeMillis());
            return true;
        }
        if (frame instanceof FxFrame.ScreenFxStop stop) {
            EFFECTS.stop(stop.effect(), System.currentTimeMillis());
            return true;
        }
        return false;
    }

    /** The running screen effects, drawn under the hotbar and status bars like the vanilla vignette. */
    public static void renderEffects(UiDraw draw) {
        ScreenOverlay.draw(draw, EFFECTS, System.currentTimeMillis());
        DetectionHud.renderEdges(draw);
    }

    public static void renderHud(UiDraw draw) {
        DiscoveryHud.draw(draw);
        HudWidgetClient.render(draw);
    }

    /**
     * Follows whether this client's own player is veiled, called once per client tick: the veiled view fades in when
     * the veil appears, holds while it lasts and fades out when it ends, whatever the server resends.
     */
    public static void veiled(boolean veiled) {
        follow(EFFECTS, veiled, System.currentTimeMillis());
    }

    static void follow(ScreenEffects effects, boolean veiled, long now) {
        if (veiled && !effects.holding(VEIL)) {
            effects.start(new FxFrame.ScreenFx(VEIL, 1.0F, VEIL_FADE_IN_TICKS, -1, VEIL_FADE_OUT_TICKS, FxFrame.NO_COLOR), now);
        } else if (!veiled && effects.holding(VEIL)) {
            effects.stop(VEIL, now);
        }
    }

    /** Stops every effect, as when the client leaves a server or changes world. */
    public static void reset() {
        EFFECTS.clear();
    }
}
