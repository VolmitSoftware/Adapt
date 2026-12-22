package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.ui.UiDraw;

import java.util.Map;
import java.util.Objects;

/**
 * A one-line message on a paper slip at the bottom of its bounds, one control tall and led by a tick, a cross or a dot:
 * the answer to something the player did (success, failure or info) for a few seconds, or a waiting state with animated dots until the answer arrives. It never takes pointer
 * hits, so whatever lies under it stays clickable.
 *
 * <p>An answer worth celebrating is {@linkplain #herald heralded} first: for {@link #HERALD_MILLIS} it shows at
 * up to {@link Herald#scale} times the size, as large as fits whole, in the middle of a stage the screen names, over everything else on the screen,
 * then settles onto the slip for the rest of its lifetime.
 */
public class Snackbar extends UiNode {
    public static final long LIFETIME_MILLIS = 5000L;
    private static final long FADE_MILLIS = 250L;
    private static final long DOT_MILLIS = 300L;
    private static final int RISE = 4;
    private static final int MARK = 7;
    private static final int MARK_GAP = 4;
    private static final String[] DOTS = {".", "..", "..."};
    public static final long HERALD_MILLIS = 1800L;
    private static final long HERALD_IN_MILLIS = 160L;
    private static final long HERALD_OUT_MILLIS = 300L;
    private static final int HERALD_PAD = 8;
    private static final int STARS = 12;
    private static final int STAR_ARM = 3;

    private Tone tone = Tone.INFO;
    private String text = "";
    private boolean pending;
    private long shownAt = Long.MIN_VALUE;
    private Herald herald;

    public Snackbar(String id) {
        super(id);
    }

    /** The ink of a success, moss in the current tone. */
    public static int successColor() {
        return UiRamp.moss(0);
    }

    /** The ink of a failure, wine in the current tone. */
    public static int failureColor() {
        return UiRamp.wine(2);
    }

    @Override
    public String kind() {
        return "snackbar";
    }

    @Override
    public String label() {
        return LegacyText.strip(text);
    }

    @Override
    public void describe(Map<String, String> state) {
        state.put("tone", tone.name());
        state.put("pending", Boolean.toString(pending));
        state.put("live", Boolean.toString(live()));
        state.put("herald", Boolean.toString(heralding()));
    }

    public Tone tone() {
        return tone;
    }

    public String text() {
        return text;
    }

    public boolean pending() {
        return pending;
    }

    /** Shows a message for {@link #LIFETIME_MILLIS}, replacing a waiting state. */
    public void show(Tone newTone, String message) {
        tone = Objects.requireNonNull(newTone, "tone");
        text = Objects.requireNonNull(message, "message");
        pending = false;
        herald = null;
        shownAt = services().motion().now();
    }

    /** Shows a message like {@link #show}, heralded large over the stage first: see the class comment. */
    public void herald(Tone newTone, String message, Herald look) {
        show(newTone, message);
        herald = Objects.requireNonNull(look, "look");
    }

    /** Whether the message is being heralded now. */
    public boolean heralding() {
        return herald != null && !pending && shownAt != Long.MIN_VALUE && services().motion().now() - shownAt < HERALD_MILLIS;
    }

    /** Shows {@code message} with animated dots until {@link #show} or {@link #clear} replaces it. */
    public void waiting(String message) {
        tone = Tone.INFO;
        text = Objects.requireNonNull(message, "message");
        pending = true;
        herald = null;
        shownAt = services().motion().now();
    }

    public void clear() {
        pending = false;
        text = "";
        herald = null;
        shownAt = Long.MIN_VALUE;
    }

    /** Whether anything is showing now. */
    public boolean live() {
        if (pending) {
            return true;
        }
        return shownAt != Long.MIN_VALUE && services().motion().now() - shownAt < LIFETIME_MILLIS;
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        return services().theme().controlHeight();
    }

    @Override
    protected void paint(UiFrame frame) {
        if (!live() || heralding()) {
            return;
        }
        UiDraw draw = frame.draw();
        UiTheme theme = frame.theme();
        UiMotion motion = frame.motion();
        long age = motion.now() - shownAt;
        long settledAt = herald == null ? shownAt : shownAt + HERALD_MILLIS;
        float alpha = pending ? 1.0F : UiEase.clamp((LIFETIME_MILLIS - age) / (float) FADE_MILLIS);
        float rise = UiEase.outCubic(motion.progress(settledAt, FADE_MILLIS));
        UiRect box = bounds();
        String shown = pending ? text + DOTS[(int) (Math.max(0L, age) / DOT_MILLIS % DOTS.length)] : text;
        int pad = UiControl.TEXT_INSET;
        int lead = MARK + MARK_GAP;
        int maxText = Math.max(0, box.width() - pad * 2 - lead);
        String line = LegacyText.truncate(draw, shown, maxText);
        int textWidth = pending ? Math.min(maxText, draw.textWidth(text + DOTS[DOTS.length - 1])) : draw.textWidth(line);
        int width = Math.min(box.width(), textWidth + pad * 2 + lead);
        int height = theme.controlHeight();
        int left = box.x() + (box.width() - width) / 2;
        int top = box.bottom() - height + Math.round((1.0F - rise) * RISE);
        int color = switch (tone) {
            case SUCCESS -> successColor();
            case FAILURE -> failureColor();
            case INFO -> theme.textMuted();
        };
        UiTome.soft(draw, left, top, left + width, top + height, UiEase.fade(theme.tooltip(), alpha));
        UiTome.softEdge(draw, left, top, width, height, UiEase.fade(theme.tooltipBorderBottom(), alpha));
        mark(draw, tone, left + pad, top + (height - MARK) / 2, UiEase.fade(color, alpha));
        int textColor = tone == Tone.INFO ? theme.text() : color;
        draw.text(line, left + pad + lead, UiControl.textY(top, height), UiEase.fade(textColor, Math.max(alpha, 0.02F)), false);
    }

    /**
     * Paints the heralded message centred on {@code stage}, on a layer of its own above the screen. The screen calls
     * this after everything else is drawn; it draws nothing when no message is being heralded.
     */
    public void paintHerald(UiFrame frame, UiRect stage) {
        if (!heralding() || stage.isEmpty()) {
            return;
        }
        UiDraw draw = frame.draw();
        UiTheme theme = frame.theme();
        long age = frame.motion().now() - shownAt;
        float in = UiEase.outCubic(UiEase.clamp(age / (float) HERALD_IN_MILLIS));
        float alpha = Math.min(in, UiEase.clamp((HERALD_MILLIS - age) / (float) HERALD_OUT_MILLIS));
        int lead = MARK + MARK_GAP;
        int whole = lead + draw.textWidth(text) + HERALD_PAD * 2;
        int scale = Math.max(1, Math.min(herald.scale(), stage.width() / Math.max(1, whole)));
        int maxText = Math.max(0, stage.width() / scale - HERALD_PAD * 2 - lead);
        String line = LegacyText.truncate(draw, text, maxText);
        int innerWidth = lead + draw.textWidth(line);
        int innerHeight = Math.max(MARK, draw.lineHeight());
        int width = (innerWidth + HERALD_PAD * 2) * scale;
        int height = (innerHeight + HERALD_PAD) * scale;
        int centerX = stage.centerX();
        int centerY = stage.centerY() + Math.round((1.0F - in) * RISE * scale);
        int left = centerX - width / 2;
        int top = centerY - height / 2;
        draw.nextLayer();
        if (herald.stars()) {
            stars(draw, centerX, centerY, width, height, scale, age, UiEase.fade(herald.ink(), alpha));
        }
        UiTome.soft(draw, left, top, left + width, top + height, UiEase.fade(theme.tooltip(), alpha));
        UiTome.softEdge(draw, left, top, width, height, UiEase.fade(herald.ink(), alpha));
        int ink = UiEase.fade(herald.ink(), Math.max(alpha, 0.02F));
        draw.pushPose();
        draw.translate(left + HERALD_PAD * scale, top + HERALD_PAD * scale / 2);
        draw.scale(scale, scale);
        mark(draw, tone, 0, (innerHeight - MARK) / 2, ink);
        draw.text(line, lead, (innerHeight - draw.lineHeight()) / 2 + 1, ink, false);
        draw.popPose();
    }

    /** Four-point stars in the plate's ink thrown out from behind it and fading as they go, one burst per heralding. */
    private static void stars(UiDraw draw, int centerX, int centerY, int width, int height, int scale, long age, int color) {
        float travel = UiEase.outCubic(UiEase.clamp(age / (float) (HERALD_MILLIS - HERALD_OUT_MILLIS)));
        float reachX = width / 2.0F + 18.0F * scale;
        float reachY = height / 2.0F + 14.0F * scale;
        int arm = STAR_ARM * scale;
        int thick = Math.max(1, scale / 2);
        for (int index = 0; index < STARS; index++) {
            double angle = Math.PI * 2.0 * (index + 0.5) / STARS;
            int x = Math.round(centerX + (float) Math.cos(angle) * reachX * (0.35F + 0.65F * travel));
            int y = Math.round(centerY + (float) Math.sin(angle) * reachY * (0.35F + 0.65F * travel));
            draw.fill(x - arm, y, x + arm + thick, y + thick, color);
            draw.fill(x, y - arm, x + thick, y + arm + thick, color);
        }
    }

    /** How a heralded message looks: the ink of its plate, mark, text and stars, whether stars burst from behind it, and how many times the slip's size it shows at. */
    public record Herald(int ink, boolean stars, int scale) {
    }

    /** The tone's mark, {@link #MARK} square at (x, y): a tick, a cross or a dot, so the tone does not rest on colour. */
    private static void mark(UiDraw draw, Tone tone, int x, int y, int color) {
        String[] rows = switch (tone) {
            case SUCCESS -> new String[] {".......", "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};
            case FAILURE -> new String[] {"##...##", "###.###", ".#####.", "..###..", ".#####.", "###.###", "##...##"};
            case INFO -> new String[] {".......", "..###..", ".#####.", ".#####.", ".#####.", "..###..", "......."};
        };
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < rows[row].length(); column++) {
                if (rows[row].charAt(column) == '#') {
                    draw.fill(x + column, y + row, x + column + 1, y + row + 1, color);
                }
            }
        }
    }

    public enum Tone {
        INFO,
        SUCCESS,
        FAILURE
    }
}
