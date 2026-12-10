package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.skin.SkinPainter;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.MinecraftScreens;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;

import java.util.List;

/**
 * The kit header over a vanilla window the server opened for Adapt: the kit's plate above the screen, as
 * {@link SkinPlan} plans it for a station window, carrying the window's item, how far away a container opened from afar
 * stands and, for a brewing stand, its bubbles rising while it brews and its blaze fuel.
 */
public final class MenuHeaderClient {
    private static final int WINDOW_WIDTH = 176;
    private static final int ICON_X = 2;
    private static final int ICON_Y = 2;
    private static final int BUBBLES_X = 20;
    private static final int LABEL_Y = 6;
    private static final int BUBBLE = 0xFFB8E0FF;
    private static final int FUEL = 0xFFE8A33D;
    private static final int FULL_BREW_TICKS = 400;
    private static final int FULL_FUEL = 20;
    private static volatile long lastScreenFrame;
    private static Header header;
    private static SkinPainter plate;

    record ActiveMenu(AbstractContainerMenu menu, Object world) {
        boolean matches(ActiveMenu other) {
            return other != null && other.menu == menu && other.world == world;
        }
    }

    private record Header(ActiveMenu menu, FxArgs args) {
    }

    private MenuHeaderClient() {
    }

    static ActiveMenu activeMenu() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null
                || !(MinecraftScreens.current(minecraft) instanceof AbstractContainerScreen<?> screen)
                || screen.getMenu() == minecraft.player.inventoryMenu || screen.getMenu() != minecraft.player.containerMenu) {
            return null;
        }
        return new ActiveMenu(screen.getMenu(), minecraft.level);
    }

    static void show(ActiveMenu menu, FxArgs args) {
        header = menu == null ? null : new Header(menu, args);
        lastScreenFrame = 0L;
    }

    static void clear(String key) {
        if (key == null || header != null && key.equals(header.args().text(HudWidgets.KEY, ""))) {
            header = null;
            lastScreenFrame = 0L;
        }
    }

    static FxArgs args(ActiveMenu active) {
        tick(active);
        return header == null ? null : header.args();
    }

    /** Draws the header above a container screen whose top-left corner is {@code left}, {@code top}. */
    public static void render(UiDraw draw, int left, int top, AbstractContainerMenu menu) {
        if (header != null) {
            render(draw, left, top, menu, activeMenu());
        }
    }

    static void render(UiDraw draw, int left, int top, AbstractContainerMenu menu, ActiveMenu active) {
        FxArgs args = args(active);
        if (args == null || active.menu() != menu) {
            return;
        }
        paint(draw, left, top, args, PageTone.current());
        if (menu instanceof BrewingStandMenu stand) {
            brewing(draw, left + BUBBLES_X, top - SkinPlan.HEADER_HEIGHT + ICON_Y, stand.getBrewingTicks(), stand.getFuel());
        }
        lastScreenFrame = System.currentTimeMillis();
    }

    /** The plate in the header's kit and tone, its item and its distance label. */
    static void paint(UiDraw draw, int left, int top, FxArgs args, PageTone tone) {
        plate(args.text(HudWidgets.KIT, SkinPlan.FALLBACK_KIT), tone).paintBack(draw, left, top, -1);
        int y = top - SkinPlan.HEADER_HEIGHT;
        Id icon = args.id(HudWidgets.ICON_ID, null);
        if (icon != null) {
            draw.item(icon.toString(), null, left + ICON_X, y + ICON_Y);
        }
        int distance = (int) Math.round(args.number(HudWidgets.VALUE, 0.0D));
        String label = args.text(HudWidgets.LABEL, distance > 0 ? distance + "m" : "");
        if (!label.isEmpty()) {
            int right = left + WINDOW_WIDTH - SkinPlan.PAGE_MARGIN;
            draw.text(label, right - draw.textWidth(label), y + LABEL_Y, SkinPlan.ink(SkinPlan.Ink.TEXT, tone), false);
        }
    }

    /** The header plate of {@code kit}, planned once and again only when the kit changes. */
    private static SkinPainter plate(String kit, PageTone tone) {
        SkinPainter current = plate;
        if (current == null || !current.view().skin().kit().equals(kit)) {
            current = new SkinPainter(new SkinView(0, 1, MenuSkin.builder("adapt:header", kit).build(), List.of()),
                    SkinPlan.Window.STATION, "", tone);
            plate = current;
        }
        current.tone(tone);
        return current;
    }

    /** Three bubble columns that rise while the stand brews, faster as the brew nears its end, over a fuel bar. */
    static void brewing(UiDraw draw, int x, int y, int brewTicks, int fuel) {
        long now = System.currentTimeMillis();
        boolean brewing = brewTicks > 0;
        float done = brewing ? 1.0F - Math.min(1.0F, brewTicks / (float) FULL_BREW_TICKS) : 0.0F;
        long step = Math.max(40L, 140L - (long) (done * 90.0F));
        for (int column = 0; column < 3; column++) {
            int cx = x + column * 6;
            draw.fill(cx, y, cx + 4, y + 12, 0x60000000);
            if (!brewing) {
                continue;
            }
            for (int bubble = 0; bubble < 2; bubble++) {
                int rise = (int) (((now / step) + column * 3 + bubble * 6) % 12);
                int by = y + 11 - rise;
                draw.fill(cx + (bubble + column) % 2 + 1, by, cx + (bubble + column) % 2 + 3, by + 2, BUBBLE);
            }
        }
        int fuelWidth = Math.round(16 * Math.max(0, Math.min(FULL_FUEL, fuel)) / (float) FULL_FUEL);
        draw.fill(x, y + 13, x + 16, y + 15, 0x60000000);
        draw.fill(x, y + 13, x + fuelWidth, y + 15, FUEL);
    }

    /** Release the header when its container closes, even while no inventory contents are drawing. */
    public static void tick() {
        if (header != null) {
            tick(activeMenu());
        }
    }

    static void tick(ActiveMenu active) {
        if (header != null && !header.menu().matches(active)) {
            clear(null);
        }
    }
}
