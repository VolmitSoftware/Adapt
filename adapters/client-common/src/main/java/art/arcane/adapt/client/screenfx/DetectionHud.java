package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The sneaking viewer's detection HUD from {@link HudWidgets#DETECTION}: a pixel eye just above the crosshair that
 * opens as awareness rises, and soft wedges on the screen edge toward each creature noticing the viewer. Every value
 * eases toward what the server last sent, so scans every quarter second read as one smooth change.
 */
public final class DetectionHud {
    static final int MAX_SOURCES = 8;
    private static final float OPEN_PER_SECOND = 2.6F;
    private static final float SHUT_PER_SECOND = 1.4F;
    private static final float FADE_PER_SECOND = 4.0F;
    private static final float WEDGE_PER_SECOND = 2.2F;
    private static final double FOLLOW_PER_SECOND = 8.0D;
    private static final double WEDGE_SPREAD = 26.0D;
    private static final float WEDGE_REACH = 0.22F;
    /** Segments along the short screen side, so a large GUI draws as many segments as a small one. */
    private static final int WEDGE_SPANS = 60;
    /** Rows inward at the deepest point of a wedge; each row is at least one GUI unit. */
    private static final int WEDGE_ROWS = 24;
    /**
     * Fills per GUI layer. The GUI checks each new element against every element already in its layer, so a wedge
     * starts a fresh layer this often to keep that check short.
     */
    static final int FILLS_PER_LAYER = 96;
    private static final int EYE_HALF_WIDTH = 7;
    private static final int EYE_RISE = HudWidgetClient.CROSSHAIR_CLEAR + 6;
    private static final int LID = 0xFF2E2840;
    private static final int LID_SHADE = 0xFF5A5070;
    private static final int WHITE = 0xFFEDEAF2;
    private static final int IRIS = 0xFF4A3F6E;
    private static final int SPOTTED = 0xFFD63030;
    private static final int WARY_EDGE = 0x5E4A86;
    private static final int THREAT_EDGE = 0xD63030;

    private static final DetectionHud INSTANCE = new DetectionHud();

    private final Map<UUID, Source> sources = new LinkedHashMap<>();
    private boolean active;
    private float target;
    private float open;
    private float alpha;
    private long lastFrame;

    static final class Source {
        private Vec3 at;
        private Vec3 shownAt;
        private float aware;
        private float shown;

        Source(Vec3 at) {
            this.at = at;
            this.shownAt = at;
        }

        float shown() {
            return shown;
        }
    }

    DetectionHud() {
    }

    static DetectionHud instance() {
        return INSTANCE;
    }

    /** Takes a detection update: the eye's target and every source's position and awareness. */
    synchronized void accept(FxArgs args) {
        active = true;
        target = clamp((float) args.number(HudWidgets.VALUE, 0.0D));
        int count = Math.max(0, Math.min(MAX_SOURCES, args.integer(HudWidgets.COUNT, 0)));
        Set<UUID> seen = new HashSet<>();
        for (int index = 0; index < count; index++) {
            UUID id = args.entity(HudWidgets.SOURCE + index, null);
            Vec3 at = args.vector(HudWidgets.AT + index, null);
            if (id == null || at == null) {
                continue;
            }
            seen.add(id);
            Source source = sources.computeIfAbsent(id, (UUID key) -> new Source(at));
            source.at = at;
            source.aware = clamp((float) args.number(HudWidgets.AWARE + index, 0.0D));
        }
        for (Map.Entry<UUID, Source> entry : sources.entrySet()) {
            if (!seen.contains(entry.getKey())) {
                entry.getValue().aware = 0.0F;
            }
        }
    }

    /** The viewer stopped sneaking: everything eases out and is dropped once gone. */
    synchronized void clear() {
        active = false;
        target = 0.0F;
        for (Source source : sources.values()) {
            source.aware = 0.0F;
        }
    }

    synchronized void reset() {
        sources.clear();
        active = false;
        target = 0.0F;
        open = 0.0F;
        alpha = 0.0F;
        lastFrame = 0L;
    }

    /** Moves every shown value toward its target by the time since the last frame. */
    synchronized void advance(long now) {
        float seconds = lastFrame == 0L ? 0.0F : Math.min(0.25F, (now - lastFrame) / 1000.0F);
        lastFrame = now;
        open = toward(open, target, (target > open ? OPEN_PER_SECOND : SHUT_PER_SECOND) * seconds);
        alpha = toward(alpha, active ? 1.0F : 0.0F, FADE_PER_SECOND * seconds);
        double follow = 1.0D - Math.exp(-FOLLOW_PER_SECOND * seconds);
        Iterator<Source> iterator = sources.values().iterator();
        while (iterator.hasNext()) {
            Source source = iterator.next();
            source.shown = toward(source.shown, source.aware, WEDGE_PER_SECOND * seconds);
            source.shownAt = source.shownAt.add(source.at.subtract(source.shownAt).multiply(follow));
            if (source.aware <= 0.0F && source.shown <= 0.0F) {
                iterator.remove();
            }
        }
        if (!active && alpha <= 0.0F) {
            open = 0.0F;
        }
    }

    synchronized float open() {
        return open;
    }

    synchronized float alpha() {
        return alpha;
    }

    synchronized List<Source> sources() {
        return new ArrayList<>(sources.values());
    }

    synchronized boolean idle() {
        return !active && alpha <= 0.0F && sources.isEmpty();
    }

    /** The wedges, drawn with the screen edge effects under the hotbar like the vanilla vignette. */
    static void renderEdges(UiDraw draw) {
        DetectionHud hud = INSTANCE;
        hud.advance(System.currentTimeMillis());
        if (hud.idle()) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        for (Source source : hud.sources()) {
            if (source.shown <= 0.0F) {
                continue;
            }
            double bearing = bearing(player.getX(), player.getZ(), player.getYRot(), source.shownAt.x(), source.shownAt.z());
            wedge(draw, bearing, source.shown);
        }
    }

    /** The eye, drawn on the HUD layer over the crosshair. */
    static void renderEye(UiDraw draw) {
        DetectionHud hud = INSTANCE;
        float alpha = hud.alpha();
        if (alpha <= 0.0F) {
            return;
        }
        eye(draw, draw.width() / 2, draw.height() / 2 - EYE_RISE, hud.open(), alpha);
    }

    /**
     * Degrees from straight ahead to {@code (x, z)} for a viewer at {@code (fromX, fromZ)} facing {@code yaw}: 0 ahead,
     * positive to the right, up to 180 behind.
     */
    static double bearing(double fromX, double fromZ, float yaw, double x, double z) {
        double face = Math.toDegrees(Math.atan2(-(x - fromX), z - fromZ));
        double relative = (face - yaw) % 360.0D;
        if (relative > 180.0D) {
            relative -= 360.0D;
        } else if (relative <= -180.0D) {
            relative += 360.0D;
        }
        return relative;
    }

    /**
     * A soft wedge on the screen edge where a line from the centre at {@code bearing} meets it: strongest on that line
     * and at the edge, falling off along the edge and inwards on squared curves. Each point is weighed by its own
     * bearing and the edges meet on mitred corners, so a wedge toward a corner covers each point once, without a seam.
     */
    static void wedge(UiDraw draw, double bearing, float aware) {
        int width = draw.width();
        int height = draw.height();
        int depth = Math.max(4, Math.round(Math.min(width, height) * WEDGE_REACH * (0.6F + 0.4F * aware)));
        int rgb = mix(WARY_EDGE, THREAT_EDGE, aware >= 1.0F ? 1.0F : aware * 0.6F);
        int span = Math.max(2, Math.min(width, height) / WEDGE_SPANS);
        int row = Math.max(1, (depth + WEDGE_ROWS - 1) / WEDGE_ROWS);
        draw.nextLayer();
        int layered = 0;
        for (int along = 0; along < width; along += span) {
            int right = Math.min(width, along + span);
            layered = layer(draw, layered + band(draw, bearing, aware, rgb, depth, row, along, right, true, true));
            layered = layer(draw, layered + band(draw, bearing, aware, rgb, depth, row, along, right, true, false));
        }
        for (int along = 0; along < height; along += span) {
            int bottom = Math.min(height, along + span);
            layered = layer(draw, layered + band(draw, bearing, aware, rgb, depth, row, along, bottom, false, true));
            layered = layer(draw, layered + band(draw, bearing, aware, rgb, depth, row, along, bottom, false, false));
        }
    }

    /** Starts a new layer once {@code layered} fills share the current one; returns the fills now in it. */
    private static int layer(UiDraw draw, int layered) {
        if (layered < FILLS_PER_LAYER) {
            return layered;
        }
        draw.nextLayer();
        return 0;
    }

    /**
     * One edge segment from {@code from} to {@code to}, inwards up to {@code depth} in rows {@code step} deep; the
     * top and bottom edges own each point nearer them than a side, the sides the rest. Returns the fills drawn.
     */
    private static int band(UiDraw draw, double bearing, float aware, int rgb, int depth, int step, int from, int to,
                             boolean horizontal, boolean leading) {
        int width = draw.width();
        int height = draw.height();
        double mid = (from + to) / 2.0D;
        if (!near(bearing, at(mid, 0.0D, horizontal, leading, width, height),
                at(mid, depth, horizontal, leading, width, height))) {
            return 0;
        }
        int fills = 0;
        for (int inner = 0; inner < depth; inner += step) {
            int outer = inner + step;
            float weight = weight(at(mid, (inner + outer) / 2.0D, horizontal, leading, width, height), bearing);
            float reach = Math.max(step, depth * (0.35F + 0.65F * weight));
            if (weight <= 0.0F || inner >= reach) {
                continue;
            }
            float fall = 1.0F - inner / reach;
            int color = ScreenOverlay.argb(rgb, 0.75F * aware * weight * fall * fall);
            if ((color >>> 24) == 0) {
                continue;
            }
            if (horizontal) {
                int top = leading ? inner : height - outer;
                int bottom = leading ? outer : height - inner;
                int left = Math.max(from, inner);
                int right = Math.min(to, width - inner);
                if (right > left) {
                    draw.fill(left, top, right, bottom, color);
                    fills++;
                }
            } else {
                int left = leading ? inner : width - outer;
                int right = leading ? outer : width - inner;
                int top = Math.max(from, outer);
                int bottom = Math.min(to, height - outer);
                if (bottom > top) {
                    draw.fill(left, top, right, bottom, color);
                    fills++;
                }
            }
        }
        return fills;
    }

    /**
     * The screen bearing of the point {@code along} an edge and {@code in} from it: 0 straight up from the centre,
     * positive to the right.
     */
    private static double at(double along, double in, boolean horizontal, boolean leading, int width, int height) {
        double x = horizontal ? along : leading ? in : width - in;
        double y = horizontal ? leading ? in : height - in : along;
        return Math.toDegrees(Math.atan2(x - width / 2.0D, height / 2.0D - y));
    }

    /** Whether any bearing between {@code first} and {@code second} (less than half a turn apart) is in the wedge. */
    private static boolean near(double bearing, double first, double second) {
        double a = signed(first - bearing);
        double b = signed(second - bearing);
        return Math.min(Math.abs(a), Math.abs(b)) < WEDGE_SPREAD || (a < 0.0D) != (b < 0.0D) && Math.abs(a - b) < 180.0D;
    }

    private static double signed(double degrees) {
        return ((degrees % 360.0D) + 540.0D) % 360.0D - 180.0D;
    }

    /** How strongly an edge point at screen bearing {@code at} belongs to a wedge at {@code bearing}. */
    static float weight(double at, double bearing) {
        double difference = Math.abs(((at - bearing) % 360.0D + 540.0D) % 360.0D - 180.0D);
        if (difference >= WEDGE_SPREAD) {
            return 0.0F;
        }
        float near = (float) (1.0D - difference / WEDGE_SPREAD);
        return near * near * (3.0F - 2.0F * near);
    }

    /**
     * The eye at {@code (cx, cy)}: a lid line with three lashes when shut, opening into an almond with an iris that
     * turns red once {@code open} reaches 1.
     */
    static void eye(UiDraw draw, int cx, int cy, float open, float alpha) {
        int lift = Math.round(1.0F + 2.0F * open);
        int drop = Math.round(3.0F * open);
        int lid = ScreenOverlay.argb(LID & 0xFFFFFF, alpha);
        int shade = ScreenOverlay.argb(LID_SHADE & 0xFFFFFF, alpha * 0.85F);
        boolean spotted = open >= 0.995F;
        for (int column = -EYE_HALF_WIDTH; column <= EYE_HALF_WIDTH; column++) {
            float curve = 1.0F - (column * column) / (float) ((EYE_HALF_WIDTH + 1) * (EYE_HALF_WIDTH + 1));
            int top = cy - Math.round(lift * curve);
            int bottom = cy + Math.round(drop * curve);
            if (bottom - top > 1) {
                draw.fill(cx + column, top + 1, cx + column + 1, bottom, ScreenOverlay.argb(WHITE & 0xFFFFFF, alpha * open));
            }
            draw.fill(cx + column, top, cx + column + 1, top + 1, lid);
            if (drop > 0) {
                draw.fill(cx + column, bottom, cx + column + 1, bottom + 1, shade);
            }
        }
        if (drop == 0) {
            for (int lash = -1; lash <= 1; lash++) {
                int x = cx + lash * 3;
                draw.fill(x, cy + 1, x + 1, cy + 2 + (lash == 0 ? 1 : 0), lid);
            }
            return;
        }
        int radius = Math.min(drop, lift);
        int iris = ScreenOverlay.argb((spotted ? SPOTTED : IRIS) & 0xFFFFFF, alpha * Math.min(1.0F, open * 1.5F));
        for (int dy = -radius; dy <= radius; dy++) {
            int span = (int) Math.floor(Math.sqrt(radius * radius - dy * dy + 0.5D));
            draw.fill(cx - span, cy + dy, cx + span + 1, cy + dy + 1, iris);
        }
        if (radius >= 2) {
            draw.fill(cx, cy, cx + 1, cy + 1, ScreenOverlay.argb(0x120C1E, alpha));
        }
    }

    private static int mix(int from, int to, float share) {
        float t = clamp(share);
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (r << 16) | (g << 8) | b;
    }

    private static float toward(float value, float goal, float step) {
        if (value < goal) {
            return Math.min(goal, value + step);
        }
        return Math.max(goal, value - step);
    }

    private static float clamp(float value) {
        return Float.isFinite(value) ? Math.max(0.0F, Math.min(1.0F, value)) : 0.0F;
    }
}
