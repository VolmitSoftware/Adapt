package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.hud.HudVanilla;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Discovery's HUD pieces, fed by its renderer cues: the Trailblazer banner, the Field Notes sketch panel and the Sixth
 * Sense compass. Each one fades and slides in, holds, then slides out; nothing strobes. The compass and the banner sit
 * under two boss bars, the banner under the compass, and both move down off any Adapt HUD box in their way.
 */
public final class DiscoveryHud {
    private static final long BANNER_MILLIS = 3600L;
    private static final long NOTES_MILLIS = 4200L;
    private static final long SLIDE_MILLIS = 280L;
    private static final long SKETCH_MILLIS = 900L;
    private static final long PIN_FADE_MILLIS = 200L;
    /** How far apart pins past the same end of the compass sit, nearest outermost. */
    private static final int EDGE_STEP = 5;
    private static final String NO_SKETCH = "minecraft:book";
    private static final int INK = 0x1E2433;
    private static final int INK_BLUE = 0x2B3A67;
    private static final int PAPER = 0xE9DFC4;
    private static final int GOLD = 0xE8C44A;
    private static final int CYAN = 0x64E1FF;
    private static final int COMPASS_HALF = 80;
    private static final int COMPASS_MIN_HALF = 40;
    /** Vanilla toasts at the top right, plus a gap; the compass narrows on small screens to keep clear of them. */
    private static final int TOASTS = 164;
    private static final int COMPASS_ROWS = 3;
    private static final int BANNER_HEIGHT = 24;
    private static final int TOP = (int) HudVanilla.BOSS_BARS + 2;
    private static final double COMPASS_SPAN = 90.0D;

    private static final int NOTES_WIDTH = 112;
    private static final int NOTES_HEIGHT = 46;
    private static final int NOTES_LEFT = 8;
    private static final int NOTES_GAP = 4;
    private static final int MAX_AVOIDED = 64;

    private static final Map<String, Pin> PINS = new LinkedHashMap<>();
    private static final double[] AVOIDED = new double[MAX_AVOIDED * 4];
    private static ToIntFunction<double[]> occupied = (double[] out) -> 0;
    private static Banner banner;
    private static Notes notes;

    private record Banner(String title, boolean structure, long start) {
    }

    private record Notes(Id species, double bonus, boolean doubled, long start) {
    }

    private record Pin(double bearing, double distance, long start, long until) {
        /** 0 to 1 over the fade in, 1 while held, back to 0 over the fade out before {@code until}. */
        double shown(long now) {
            double in = Math.min(1.0D, (now - start) / (double) PIN_FADE_MILLIS);
            double out = Math.min(1.0D, (until - now) / (double) PIN_FADE_MILLIS);
            return Ease.SMOOTH.apply(Math.min(in, out));
        }
    }

    private DiscoveryHud() {
    }

    /** Where the Adapt HUD drew its widgets last frame, as {@code x, y, width, height} boxes; Field Notes keeps clear of them. */
    public static synchronized void avoid(ToIntFunction<double[]> drawn) {
        occupied = drawn;
    }

    /** Whether the cue's {@code viewer} argument names this client's player. */
    static boolean forMe(FxArgs args) {
        UUID viewer = args.entity("viewer", null);
        LocalPlayer player = Minecraft.getInstance().player;
        return viewer != null && player != null && viewer.equals(player.getUUID());
    }

    static synchronized void banner(FxArgs args) {
        Id place = args.id("place", null);
        Id biome = args.id("biome", null);
        String title;
        if (place != null) {
            title = pretty(place.path());
        } else if (biome != null) {
            String key = "biome." + biome.namespace() + "." + biome.path().replace('/', '.');
            title = named(key, biome.path());
        } else {
            title = "";
        }
        banner = new Banner(title, args.flag("structure"), System.currentTimeMillis());
    }

    static synchronized void notes(FxArgs args) {
        Id species = args.id("species", null);
        if (species == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean doubled = args.flag("doubled");
        if (doubled && notes != null && notes.species().equals(species) && now - notes.start() < NOTES_MILLIS) {
            notes = new Notes(species, args.number("bonus", notes.bonus()), true, notes.start());
            return;
        }
        notes = new Notes(species, args.number("bonus", 0.0D), doubled, now);
    }

    static synchronized void compass(FxArgs args) {
        String key = args.text("key", "structure");
        long now = System.currentTimeMillis();
        long until = now + Math.max(1, args.integer("ticks", 50)) * 50L;
        Pin was = PINS.get(key);
        long start = was != null && was.until() > now ? was.start() : now;
        PINS.put(key, new Pin(args.number("bearing", 0.0D), args.number("distance", 0.0D), start, until));
    }

    /** Draws whatever is showing; the HUD layer calls it every frame. */
    public static synchronized void draw(UiDraw draw) {
        long now = System.currentTimeMillis();
        int below = drawCompass(draw, now);
        if (banner != null) {
            if (now - banner.start() > BANNER_MILLIS) {
                banner = null;
            } else {
                drawBanner(draw, banner, now, below);
            }
        }
        if (notes != null) {
            if (now - notes.start() > NOTES_MILLIS) {
                notes = null;
            } else {
                drawNotes(draw, notes, now);
            }
        }
    }

    /** 0 to 1 over the slide in, 1 while held, back to 0 over the slide out. */
    private static double slide(long age, long total) {
        double in = Math.min(1.0D, age / (double) SLIDE_MILLIS);
        double out = Math.min(1.0D, Math.max(0.0D, (total - age) / (double) SLIDE_MILLIS));
        return Ease.SMOOTH.apply(Math.min(in, out));
    }

    private static void drawBanner(UiDraw draw, Banner shown, long now, int from) {
        double t = slide(now - shown.start(), BANNER_MILLIS);
        int accent = shown.structure() ? GOLD : CYAN;
        int width = Math.max(120, draw.textWidth(shown.title()) + 44);
        int height = BANNER_HEIGHT;
        int left = (draw.width() - width) / 2;
        int rest = clearTop(left, width, height, from, draw.height() / 2 - height, AVOIDED, occupied.applyAsInt(AVOIDED));
        int top = (int) Math.round(-height + (height + rest) * t);
        int alpha = (int) Math.round(210 * t);
        draw.gradient(left, top, left + width, top + height, argb(INK, alpha), argb(INK_BLUE, alpha));
        draw.fill(left, top + height - 1, left + width, top + height, argb(accent, (int) Math.round(255 * t)));
        draw.fill(left, top, left + 2, top + height, argb(accent, (int) Math.round(255 * t)));
        if (t > 0.6D) {
            draw.item(shown.structure() ? "minecraft:filled_map" : "minecraft:map", null, left + 6, top + 4);
            draw.text(shown.title(), left + 28, top + 8, argb(PAPER, 255), true);
        }
    }

    private static void drawNotes(UiDraw draw, Notes shown, long now) {
        long age = now - shown.start();
        double t = slide(age, NOTES_MILLIS);
        int width = NOTES_WIDTH;
        int height = NOTES_HEIGHT;
        int top = notesTop(draw.width(), draw.height(), AVOIDED, occupied.applyAsInt(AVOIDED));
        int left = (int) Math.round(-width + (width + NOTES_LEFT) * t);
        int alpha = (int) Math.round(235 * t);
        draw.fill(left, top, left + width, top + height, argb(PAPER, alpha));
        draw.outline(left, top, width, height, argb(INK, alpha));
        for (int rule = top + 14; rule < top + height - 2; rule += 8) {
            draw.fill(left + 24, rule, left + width - 4, rule + 1, argb(0x9DB3D9, (int) Math.round(120 * t)));
        }
        draw.fill(left + 22, top + 2, left + 23, top + height - 2, argb(0xC0392B, (int) Math.round(140 * t)));
        if (t < 0.6D) {
            return;
        }
        double sketch = Math.min(1.0D, Math.max(0.0D, (age - SLIDE_MILLIS) / (double) SKETCH_MILLIS));
        int reveal = (int) Math.round(16 * sketch);
        if (reveal > 0) {
            draw.pushScissor(left + 3, top + 3 + 16 - reveal, left + 19, top + 19);
            String egg = shown.species().namespace() + ":" + shown.species().path() + "_spawn_egg";
            draw.item(draw.hasItem(egg) ? egg : NO_SKETCH, null, left + 3, top + 3);
            draw.popScissor();
            draw.fill(left + 3, top + 3 + 16 - reveal, left + 19, top + 4 + 16 - reveal, argb(INK, 200));
        }
        String name = species(shown.species());
        draw.text(name, left + 26, top + 4, argb(INK, 255), false);
        if (sketch >= 1.0D) {
            String bonus = damageBonus(shown.bonus());
            if (!bonus.isEmpty()) {
                String label = named("attribute.name.attack_damage", "attack_damage");
                draw.text(LegacyText.truncate(draw, label, NOTES_WIDTH - 12), left + 6, top + 32, argb(INK, 255), false);
            }
            draw.text(bonus, left + 26, top + 18, argb(INK_BLUE, 255), false);
            int tick = left + 26 + draw.textWidth(bonus) + 4;
            draw.text("•", tick, top + 18, argb(0x2E8B3A, 255), false);
            if (shown.doubled()) {
                draw.text("•", tick + 6, top + 18, argb(0x2E8B3A, 255), false);
            }
        }
    }

    /**
     * The top of the Field Notes panel at the left edge: just above the middle of the screen, kept above chat and moved
     * off any of the {@code count} HUD boxes in {@code boxes} it would cover, nearest first.
     */
    static int notesTop(int screenWidth, int screenHeight, double[] boxes, int count) {
        int lowest = (int) Math.floor(screenHeight - HudVanilla.CHAT_RISE) - NOTES_HEIGHT - NOTES_GAP;
        int highest = NOTES_GAP;
        int preferred = Math.max(highest, Math.min(lowest, screenHeight / 2 - NOTES_HEIGHT - 8));
        if (lowest <= highest) {
            return highest;
        }
        for (int step = 0; step <= lowest - highest; step++) {
            int up = preferred - step;
            if (up >= highest && clear(up, boxes, count)) {
                return up;
            }
            int down = preferred + step;
            if (step > 0 && down <= lowest && clear(down, boxes, count)) {
                return down;
            }
        }
        return preferred;
    }

    /**
     * The first top from {@code from} down to {@code lowest} where a {@code width} by {@code height} box at {@code left}
     * clears the {@code count} HUD boxes in {@code boxes}; {@code from} when none does.
     */
    static int clearTop(int left, int width, int height, int from, int lowest, double[] boxes, int count) {
        for (int top = from; top <= lowest; top++) {
            if (clear(left, width, top, height, boxes, count)) {
                return top;
            }
        }
        return from;
    }

    private static boolean clear(int top, double[] boxes, int count) {
        return clear(NOTES_LEFT, NOTES_WIDTH, top, NOTES_HEIGHT, boxes, count);
    }

    private static boolean clear(int boxLeft, int boxWidth, int top, int boxHeight, double[] boxes, int count) {
        double left = boxLeft - NOTES_GAP;
        double right = boxLeft + boxWidth + NOTES_GAP;
        double upper = top - NOTES_GAP;
        double lower = top + boxHeight + NOTES_GAP;
        for (int index = 0; index < count; index++) {
            double x = boxes[index * 4];
            double y = boxes[index * 4 + 1];
            double w = boxes[index * 4 + 2];
            double h = boxes[index * 4 + 3];
            if (x < right && left < x + w && y < lower && upper < y + h) {
                return false;
            }
        }
        return true;
    }

    /** Draws the compass when a pin is showing; returns the top left free under it for the banner. */
    private static int drawCompass(UiDraw draw, long now) {
        PINS.values().removeIf((Pin pin) -> pin.until() <= now);
        LocalPlayer player = Minecraft.getInstance().player;
        if (PINS.isEmpty() || player == null) {
            return TOP;
        }
        int center = draw.width() / 2;
        int half = compassHalf(draw.width());
        List<Pin> pins = nearest(PINS.values());
        int rows = pins.size();
        int height = 11 + rows * 9;
        int top = clearTop(center - half, half * 2, height, TOP, draw.height() / 2 - height, AVOIDED,
                occupied.applyAsInt(AVOIDED));
        double bar = 0.0D;
        for (Pin pin : pins) {
            bar = Math.max(bar, pin.shown(now));
        }
        draw.fill(center - half, top, center + half, top + 9, argb(0x101420, (int) Math.round(0x90 * bar)));
        draw.fill(center, top - 2, center + 1, top, argb(PAPER, (int) Math.round(200 * bar)));
        double yaw = player.getYRot();
        int leftEdge = 0;
        int rightEdge = 0;
        for (int row = 0; row < rows; row++) {
            Pin pin = pins.get(row);
            double shown = pin.shown(now);
            double relative = wrap(pin.bearing() - yaw);
            double clamped = Math.max(-COMPASS_SPAN, Math.min(COMPASS_SPAN, relative));
            int x = center + (int) Math.round(clamped / COMPASS_SPAN * half);
            if (relative > COMPASS_SPAN) {
                x -= EDGE_STEP * rightEdge++;
            } else if (relative < -COMPASS_SPAN) {
                x += EDGE_STEP * leftEdge++;
            }
            int color = Math.abs(relative) > COMPASS_SPAN ? argb(0x9DB3D9, (int) Math.round(200 * shown))
                    : argb(CYAN, (int) Math.round(255 * shown));
            draw.fill(x - 1, top + 1, x + 2, top + 8, color);
            if (shown > 0.1D) {
                String distance = Math.round(pin.distance()) + "m";
                draw.centeredText(distance, x, top + 11 + row * 9, argb(PAPER, (int) Math.round(230 * shown)), true);
            }
        }
        return top + height + NOTES_GAP;
    }

    /** The {@link #COMPASS_ROWS} nearest pins, nearest first, one label row each. */
    private static List<Pin> nearest(Collection<Pin> all) {
        List<Pin> pins = new ArrayList<>(all);
        pins.sort(Comparator.comparingDouble(Pin::distance));
        return pins.size() > COMPASS_ROWS ? new ArrayList<>(pins.subList(0, COMPASS_ROWS)) : pins;
    }

    /** Half the compass width on a {@code screenWidth} wide screen: full size, or narrower to clear the toasts. */
    static int compassHalf(int screenWidth) {
        return Math.max(COMPASS_MIN_HALF, Math.min(COMPASS_HALF, screenWidth / 2 - TOASTS));
    }

    private static double wrap(double degrees) {
        double wrapped = degrees % 360.0D;
        if (wrapped > 180.0D) {
            wrapped -= 360.0D;
        } else if (wrapped < -180.0D) {
            wrapped += 360.0D;
        }
        return wrapped;
    }

    private static String species(Id species) {
        String key = "entity." + species.namespace() + "." + species.path();
        return named(key, species.path());
    }

    /** The translation of {@code key}, or the path made readable where no language has it. */
    private static String named(String key, String path) {
        String name = I18n.get(key);
        return name.equals(key) ? pretty(path) : name;
    }

    private static String pretty(String path) {
        String last = path.substring(path.lastIndexOf('/') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : last.split("_")) {
            if (!word.isEmpty()) {
                out.append(out.length() == 0 ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
            }
        }
        return out.toString();
    }

    /** Field Notes adds flat damage to the hit, including fractional points. */
    static String damageBonus(double value) {
        if (!Double.isFinite(value) || value <= 0) {
            return "";
        }
        BigDecimal rounded = BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP);
        return rounded.signum() == 0 ? "<0.001" : "+" + rounded.stripTrailingZeros().toPlainString();
    }

    private static int argb(int rgb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
    }
}
