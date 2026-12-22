package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiTexture;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HUD widgets the server shows with {@code ScreenPort.hud}: hourglass, effect ring, pips, meter, charge bar, closing
 * arc, second air row, food pour, counter and icon. Each is keyed by widget id and its {@code key} arg and drawn with
 * plain fills and text around the vanilla hotbar and crosshair: the hourglass and icons left of the offhand slot, pips
 * and meters stacked up from the bottom right of the hotbar past the offhand slot and attack indicator either hand
 * draws there, the charge bar under the crosshair and the closing arc as brackets either side of it. Nothing is drawn
 * within {@link #CROSSHAIR_CLEAR} of the crosshair, so the target the player aims at stays in view.
 */
public final class HudWidgetClient {
    private static final long MILLIS_PER_TICK = 50L;
    private static final int HOTBAR_HALF = 91;
    /** The offhand slot left of the hotbar, plus the gap vanilla leaves before it. */
    private static final int OFFHAND = 29;
    private static final int HOURGLASS_LEFT = HOTBAR_HALF + OFFHAND + 16;
    private static final int ICON_LEFT = HOURGLASS_LEFT + 6 + 18;
    private static final int STACK_LEFT = HOTBAR_HALF + OFFHAND + 6;
    private static final int STACK_FLOOR = 4;
    private static final int SAND = 0xFFE8C15A;
    private static final int AIR = 0xFF9FD8FF;
    private static final int BACK = 0xA0101010;
    private static final int UNPICKED = 0x8A101010;
    private static final double RING_PULSE_MILLIS = 900.0D;
    private static final long FLASH_MILLIS = 300L;
    /** Half the side of the square round the crosshair that no widget draws in, in GUI units. */
    static final int CROSSHAIR_CLEAR = 16;
    private static final int BRACKET_HALF = 10;
    private static final int BRACKET_SERIF = 3;
    private static final Map<String, Shown> SHOWN = new LinkedHashMap<>();

    private record Shown(Id widget, FxArgs args, long startedAt, long endsAt) {
    }

    private HudWidgetClient() {
    }

    public static synchronized boolean accept(FxFrame frame) {
        long now = System.currentTimeMillis();
        if (frame instanceof FxFrame.Hud hud && hud.widget().equals(HudWidgets.DETECTION)) {
            DetectionHud.instance().accept(hud.args());
            return true;
        }
        if (frame instanceof FxFrame.HudClear clear && clear.widget().equals(HudWidgets.DETECTION)) {
            DetectionHud.instance().clear();
            return true;
        }
        if (frame instanceof FxFrame.Hud hud) {
            if (hud.widget().equals(HudWidgets.MENU_HEADER)) {
                MenuHeaderClient.show(MenuHeaderClient.activeMenu(), hud.args());
                return true;
            }
            int ticks = hud.args().integer(HudWidgets.TICKS, 0);
            String key = hud.widget() + "#" + hud.args().text(HudWidgets.KEY, "");
            SHOWN.put(key, new Shown(hud.widget(), hud.args(), now,
                    ticks <= 0 ? Long.MAX_VALUE : now + ticks * MILLIS_PER_TICK));
            return true;
        }
        if (frame instanceof FxFrame.HudClear clear) {
            if (clear.widget().equals(HudWidgets.MENU_HEADER)) {
                MenuHeaderClient.clear(clear.key());
                return true;
            }
            if (clear.key() == null) {
                SHOWN.values().removeIf((Shown shown) -> shown.widget().equals(clear.widget()));
            } else {
                SHOWN.remove(clear.widget() + "#" + clear.key());
            }
            return true;
        }
        return false;
    }

    public static synchronized void reset() {
        SHOWN.clear();
        MenuHeaderClient.clear(null);
        DetectionHud.instance().reset();
    }

    /** The args of the newest {@code widget} showing now, or null. */
    public static synchronized FxArgs newest(Id widget) {
        if (HudWidgets.MENU_HEADER.equals(widget)) {
            return MenuHeaderClient.args(MenuHeaderClient.activeMenu());
        }
        long now = System.currentTimeMillis();
        FxArgs found = null;
        for (Shown shown : SHOWN.values()) {
            if (shown.widget().equals(widget) && shown.endsAt() > now) {
                found = shown.args();
            }
        }
        return found;
    }

    /** The widgets showing now, oldest first. */
    static synchronized List<Id> showing() {
        long now = System.currentTimeMillis();
        SHOWN.values().removeIf((Shown shown) -> shown.endsAt() <= now);
        List<Id> out = new ArrayList<>();
        for (Shown shown : SHOWN.values()) {
            out.add(shown.widget());
        }
        return out;
    }

    public static void render(UiDraw draw) {
        MenuHeaderClient.tick();
        DetectionHud.renderEye(draw);
        List<Shown> shown;
        long now = System.currentTimeMillis();
        synchronized (HudWidgetClient.class) {
            SHOWN.values().removeIf((Shown entry) -> entry.endsAt() <= now);
            if (SHOWN.isEmpty()) {
                return;
            }
            shown = new ArrayList<>(SHOWN.values());
        }
        int stack = draw.height() - STACK_FLOOR;
        int iconColumn = 0;
        for (Shown entry : shown) {
            float progress = progress(entry, now);
            Id widget = entry.widget();
            FxArgs args = entry.args();
            int color = 0xFF000000 | args.color(HudWidgets.COLOR, Rgb.of(0xE8C15A)).packed();
            if (widget.equals(HudWidgets.HOURGLASS)) {
                hourglass(draw, args, color, now);
            } else if (widget.equals(HudWidgets.EFFECT_RING)) {
                effectRing(draw, args, color, now);
            } else if (widget.equals(HudWidgets.PIPS)) {
                stack = pips(draw, args, color, stack);
            } else if (widget.equals(HudWidgets.METER)) {
                stack = meter(draw, args, color, stack);
            } else if (widget.equals(HudWidgets.CHARGE_BAR)) {
                chargeBar(draw, args, color, progress);
            } else if (widget.equals(HudWidgets.CLOSING_ARC)) {
                closingArc(draw, color, progress);
            } else if (widget.equals(HudWidgets.AIR_ROW)) {
                airRow(draw, args);
            } else if (widget.equals(HudWidgets.FOOD_POUR)) {
                foodPour(draw, args, color, progress);
            } else if (widget.equals(HudWidgets.COUNTER)) {
                counter(draw, args, color);
            } else if (widget.equals(HudWidgets.HEARTS)) {
                if (!hearts(draw, args, color, heartRows())) {
                    spent(entry);
                }
            } else if (widget.equals(HudWidgets.ICON)) {
                icon(draw, args, now - entry.startedAt(), progress, iconColumn++);
            } else if (widget.equals(HudWidgets.RADIAL)) {
                radial(draw, args, color);
            }
        }
    }

    private static synchronized void spent(Shown entry) {
        SHOWN.values().remove(entry);
    }

    private static HeartRows heartRows() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft == null ? null : minecraft.player;
        if (player == null) {
            return HeartRows.NONE;
        }
        return HeartRows.of(player.getMaxHealth(), player.getHealth(), player.getAbsorptionAmount());
    }

    private static float progress(Shown entry, long now) {
        if (entry.endsAt() == Long.MAX_VALUE) {
            return 0.0F;
        }
        long span = Math.max(1L, entry.endsAt() - entry.startedAt());
        return Math.max(0.0F, Math.min(1.0F, (now - entry.startedAt()) / (float) span));
    }

    private static float value(FxArgs args) {
        return (float) Math.max(0.0D, Math.min(1.0D, args.number(HudWidgets.VALUE, 0.0D)));
    }

    static void hourglass(UiDraw draw, FxArgs args, int color, long now) {
        int x = draw.width() / 2 - HOURGLASS_LEFT;
        int y = draw.height() - 22;
        float left = value(args);
        boolean reverse = args.flag(HudWidgets.REVERSE);
        int sand = color == 0xFF000000 ? SAND : color;
        draw.fill(x - 1, y - 1, x + 10, y + 21, BACK);
        draw.outline(x - 1, y - 1, 11, 22, 0xFF6B5432);
        int top = Math.round(8 * (reverse ? 1.0F - left : left));
        int bottom = 8 - top;
        draw.fill(x + 1, y + 1 + (8 - top), x + 8, y + 9, sand);
        draw.fill(x + 1, y + 11 + (8 - bottom), x + 8, y + 19, sand);
        if (top > 0 && bottom < 8) {
            int grain = (int) ((now / 60L) % 3L);
            if (reverse) {
                draw.fill(x + 4, y + 8 - grain, x + 5, y + 11 - grain, sand);
            } else {
                draw.fill(x + 4, y + 9 + grain, x + 5, y + 12 + grain, sand);
            }
        }
    }

    static void effectRing(UiDraw draw, FxArgs args, int color, long now) {
        int slot = Math.max(0, args.integer("slot", 0));
        int x = draw.width() - 25 * (slot + 1);
        int y = args.flag("harmful") ? 27 : 1;
        float fill = value(args);
        int ring = color;
        if (args.flag(HudWidgets.PULSE)) {
            double wave = 0.5D + 0.5D * Math.cos(Math.PI * 2.0D * (now % (long) RING_PULSE_MILLIS) / RING_PULSE_MILLIS);
            ring = ((int) Math.round(0xFF * (0.45D + 0.55D * wave)) << 24) | (color & 0xFFFFFF);
        }
        int perimeter = 24 * 4;
        int lit = Math.round(perimeter * fill);
        for (int step = 0; step < lit; step++) {
            int side = step / 24;
            int along = step % 24;
            int px = side == 0 ? x + along : side == 1 ? x + 23 : side == 2 ? x + 23 - along : x;
            int py = side == 0 ? y : side == 1 ? y + along : side == 2 ? y + 23 : y + 23 - along;
            draw.fill(px, py, px + 1, py + 1, ring);
        }
    }

    /** A row of pips with its bottom at {@code bottom}; returns the bottom for the next widget of the stack. */
    static int pips(UiDraw draw, FxArgs args, int color, int bottom) {
        int max = Math.max(1, Math.min(20, args.integer(HudWidgets.MAX, args.integer(HudWidgets.COUNT, 0))));
        int count = Math.max(0, Math.min(max, args.integer(HudWidgets.COUNT, 0)));
        int x = draw.width() / 2 + STACK_LEFT;
        int y = bottom - 4;
        for (int index = 0; index < max; index++) {
            int left = x + index * 6;
            draw.fill(left, y, left + 4, y + 4, index < count ? color : BACK);
        }
        return y - 4;
    }

    /** A meter, its label above it, with its bottom at {@code bottom}; returns the bottom for the next widget. */
    static int meter(UiDraw draw, FxArgs args, int color, int bottom) {
        int width = 60;
        int x = draw.width() / 2 + STACK_LEFT;
        int y = bottom - 4;
        draw.fill(x - 1, y - 1, x + width + 1, y + 4, BACK);
        draw.fill(x, y, x + Math.round(width * value(args)), y + 3, color);
        String label = args.text(HudWidgets.LABEL, "");
        if (label.isEmpty()) {
            return y - 5;
        }
        draw.text(label, x, y - 10, 0xFFFFFFFF, true);
        return y - 14;
    }

    static void chargeBar(UiDraw draw, FxArgs args, int color, float progress) {
        float from = (float) Math.max(0.0D, Math.min(1.0D, args.number(HudWidgets.FROM, value(args))));
        float fill = from + (value(args) - from) * progress;
        int width = 32;
        int x = draw.width() / 2 - width / 2;
        int y = draw.height() / 2 + CROSSHAIR_CLEAR + 2;
        draw.fill(x - 1, y - 1, x + width + 1, y + 3, BACK);
        draw.fill(x, y, x + Math.round(width * fill), y + 2, color);
    }

    /** Two brackets either side of the crosshair, outside {@link #CROSSHAIR_CLEAR}, shortening as the window closes. */
    static void closingArc(UiDraw draw, int color, float progress) {
        float left = 1.0F - progress;
        int cx = draw.width() / 2;
        int cy = draw.height() / 2;
        int reach = Math.round(BRACKET_HALF * left);
        if (reach <= 0) {
            return;
        }
        int outer = CROSSHAIR_CLEAR + 1 + BRACKET_SERIF;
        for (int side = -1; side <= 1; side += 2) {
            int spine = cx + side * outer;
            int inner = spine - side * BRACKET_SERIF;
            int from = Math.min(spine, inner);
            int to = Math.max(spine, inner) + 1;
            draw.fill(spine, cy - reach, spine + 1, cy + reach + 1, color);
            draw.fill(from, cy - reach, to, cy - reach + 1, color);
            draw.fill(from, cy + reach, to, cy + reach + 1, color);
        }
    }

    static void airRow(UiDraw draw, FxArgs args) {
        int bubbles = Math.round(10 * value(args));
        int right = draw.width() / 2 + HOTBAR_HALF;
        int y = draw.height() - 59 - 10;
        for (int index = 0; index < bubbles; index++) {
            int x = right - 9 - index * 8;
            draw.fill(x + 1, y + 1, x + 8, y + 8, AIR);
            draw.outline(x + 1, y + 1, 7, 7, 0xFF2E6FA8);
        }
    }

    static void foodPour(UiDraw draw, FxArgs args, int color, float progress) {
        float from = (float) Math.max(0.0D, Math.min(1.0D, args.number(HudWidgets.FROM, 1.0D)));
        float level = from + (value(args) - from) * progress;
        int shanks = Math.round(10 * level);
        int right = draw.width() / 2 + HOTBAR_HALF;
        int y = draw.height() - 39;
        int tint = (color & 0x00FFFFFF) | 0x90000000;
        for (int index = 0; index < 10; index++) {
            int x = right - 9 - index * 8;
            if (index >= shanks) {
                draw.fill(x + 1, y + 1, x + 8, y + 8, tint);
            }
        }
    }

    /** The player's heart rows as vanilla lays them out: health hearts, absorption hearts after them. */
    record HeartRows(int healthHearts, int absorptionHearts, int rowHeight) {
        static final HeartRows NONE = new HeartRows(0, 0, 10);

        static HeartRows of(float maxHealth, float health, float absorption) {
            float max = Math.max(maxHealth, health);
            int absorbing = (int) Math.ceil(absorption);
            int rows = (int) Math.ceil((max + absorbing) / 2.0F / 10.0F);
            return new HeartRows((int) Math.ceil(max / 2.0D), (int) Math.ceil(absorbing / 2.0D),
                    Math.max(10 - (rows - 2), 3));
        }
    }

    private static final String[] HEART = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};

    /**
     * Re-skins the hearts in a style, such as bark with grain; a colour arg tints them plainly. With the absorption flag
     * only the absorption hearts, and false once they are spent so the widget ends.
     */
    static boolean hearts(UiDraw draw, FxArgs args, int color, HeartRows rows) {
        String style = args.text(HudWidgets.LABEL, "");
        int tint = args.has(HudWidgets.COLOR) ? color : style(style);
        boolean grain = !args.has(HudWidgets.COLOR) && style.equals("bark");
        int left = draw.width() / 2 - HOTBAR_HALF;
        int top = draw.height() - 39;
        boolean absorption = args.flag(HudWidgets.ABSORPTION);
        if (absorption && rows.absorptionHearts() <= 0) {
            return false;
        }
        int from = absorption ? rows.healthHearts() : 0;
        int to = absorption ? rows.healthHearts() + rows.absorptionHearts() : rows.healthHearts();
        for (int index = from; index < to; index++) {
            int x = left + (index % 10) * 8 + 1;
            int y = top - (index / 10) * rows.rowHeight() + 1;
            heart(draw, x, y, tint, grain);
        }
        return true;
    }

    private static void heart(UiDraw draw, int x, int y, int tint, boolean grain) {
        int dark = shade(tint, 0.62F);
        int light = shade(tint, 1.3F);
        for (int row = 0; row < HEART.length; row++) {
            String line = HEART[row];
            for (int column = 0; column < line.length(); column++) {
                if (line.charAt(column) != '#') {
                    continue;
                }
                int pixel = tint;
                if (grain && (column == 2 || column == 4) && (row + column) % 3 != 0) {
                    pixel = dark;
                } else if (row == 1 && column <= 2) {
                    pixel = light;
                }
                draw.fill(x + column, y + row, x + column + 1, y + row + 1, pixel);
            }
        }
    }

    private static int shade(int color, float factor) {
        int red = Math.min(255, (int) (((color >> 16) & 0xFF) * factor));
        int green = Math.min(255, (int) (((color >> 8) & 0xFF) * factor));
        int blue = Math.min(255, (int) ((color & 0xFF) * factor));
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    private static int style(String name) {
        return switch (name) {
            case "bark" -> 0xFF8A6A44;
            case "stone" -> 0xFF9A9A9A;
            case "frost" -> 0xFF9FD8FF;
            case "ember" -> 0xFFFF7A2A;
            case "void" -> 0xFF6A3FB0;
            default -> SAND;
        };
    }

    static void counter(UiDraw draw, FxArgs args, int color) {
        String text = Integer.toString(args.integer(HudWidgets.COUNT, 0));
        int shade = args.flag(HudWidgets.FROZEN) ? 0xFF8A8A8A : color;
        draw.text(text, draw.width() / 2 + CROSSHAIR_CLEAR + 2, draw.height() / 2 - 4, shade, true);
    }

    /**
     * An item or effect icon, shown {@code age} millis ago. {@code frozen} greys it, {@code label} prints small under it,
     * {@code value} (from {@code from} over the widget's ticks) lights a ring around it, and {@code pulse} flashes a ring
     * in its colour once as it appears.
     */
    static void icon(UiDraw draw, FxArgs args, long age, float progress, int column) {
        Id icon = args.id(HudWidgets.ICON_ID, null);
        if (icon == null) {
            return;
        }
        int x = draw.width() / 2 - ICON_LEFT - column * 22;
        int y = draw.height() - 24;
        boolean frozen = args.flag(HudWidgets.FROZEN);
        if (args.flag(HudWidgets.PULSE) && !frozen && age < FLASH_MILLIS) {
            double fade = 1.0D - age / (double) FLASH_MILLIS;
            int alpha = (int) Math.round(0xFF * fade * fade);
            draw.outline(x - 2, y - 2, 20, 20, (alpha << 24) | (args.color(HudWidgets.COLOR, Rgb.of(0xE8C15A)).packed() & 0xFFFFFF));
        }
        sprite(draw, icon, x, y);
        if (frozen) {
            draw.fill(x - 1, y - 1, x + 17, y + 17, 0x9A3A3A3A);
            draw.outline(x - 2, y - 2, 20, 20, 0xFF8A8A8A);
        }
        if (args.has(HudWidgets.VALUE) || args.has(HudWidgets.FROM)) {
            float to = value(args);
            float from = (float) Math.max(0.0D, Math.min(1.0D, args.number(HudWidgets.FROM, to)));
            int color = frozen ? 0xFFB0B0B0 : 0xFF000000 | args.color(HudWidgets.COLOR, Rgb.of(0xE8C15A)).packed();
            ring(draw, x - 2, y - 2, 20, from + (to - from) * progress, color);
        }
        String label = args.text(HudWidgets.LABEL, "");
        if (!label.isEmpty()) {
            draw.pushPose();
            draw.translate(x + 8, y + 19);
            draw.scale(0.5F, 0.5F);
            draw.centeredText(label, 0, 0, frozen ? 0xFFB8B8B8 : 0xFFFFFFFF, true);
            draw.popPose();
        }
    }

    /** An effect's sprite, or an item's icon, for the 16 unit slot at {@code x}, {@code y}. */
    private static void sprite(UiDraw draw, Id icon, int x, int y) {
        String effect = effectTexture(icon.toString());
        UiTexture texture = effect == null || draw.sprites() == null ? null : draw.sprites().texture(effect);
        if (texture != null) {
            draw.blit(texture, x - 1, y - 1, 18, 18, 0, 0, texture.width(), texture.height());
        } else {
            draw.item(icon.toString(), null, x, y);
        }
    }

    /** A square ring of {@code size} lit clockwise from the top left to {@code fill}. */
    static void ring(UiDraw draw, int x, int y, int size, float fill, int color) {
        int edge = size - 1;
        int perimeter = edge * 4;
        int lit = Math.round(perimeter * Math.max(0.0F, Math.min(1.0F, fill)));
        for (int step = 0; step < lit; step++) {
            int side = step / edge;
            int along = step % edge;
            int px = side == 0 ? x + along : side == 1 ? x + edge : side == 2 ? x + edge - along : x;
            int py = side == 0 ? y : side == 1 ? y + along : side == 2 ? y + edge : y + edge - along;
            draw.fill(px, py, px + 1, py + 1, color);
        }
    }

    /** The mob effect sprite path for an effect id, or null for a malformed id. */
    static String effectTexture(String id) {
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1) {
            return null;
        }
        return id.substring(0, colon) + ":textures/mob_effect/" + id.substring(colon + 1) + ".png";
    }

    static void radial(UiDraw draw, FxArgs args, int color) {
        int count = Math.max(1, Math.min(12, args.integer(HudWidgets.COUNT, 1)));
        int picked = Math.floorMod(args.integer(HudWidgets.VALUE, 0), count);
        Id icon = args.id(HudWidgets.ICON_ID, null);
        int cx = draw.width() / 2;
        int cy = draw.height() / 2;
        int radius = 22 + count * 2;
        for (int slot = 0; slot < count; slot++) {
            double angle = Math.PI * 2.0D * slot / count - Math.PI / 2.0D;
            int x = cx + (int) Math.round(Math.cos(angle) * radius) - 9;
            int y = cy + (int) Math.round(Math.sin(angle) * radius) - 9;
            boolean active = slot == picked;
            draw.fill(x, y, x + 18, y + 18, BACK);
            draw.outline(x, y, 18, 18, active ? color : 0xFF4A4A4A);
            if (active) {
                draw.outline(x - 1, y - 1, 20, 20, color);
            }
            Id own = args.id(HudWidgets.ICON_ID + slot, icon);
            if (own != null) {
                sprite(draw, own, x + 1, y + 1);
                if (!active) {
                    draw.pushPose();
                    draw.depth(200.0F);
                    draw.fill(x + 1, y + 1, x + 17, y + 17, UNPICKED);
                    draw.popPose();
                }
            }
        }
        String label = args.text(HudWidgets.LABEL, "");
        if (!label.isEmpty()) {
            draw.centeredText(label, cx, cy + radius + 12, 0xFFFFFFFF, true);
        }
    }
}
