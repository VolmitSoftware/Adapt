package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;

/**
 * The header tab over a container opened from afar: the container's item, how far away it stands and, for a brewing
 * stand, its bubbles rising while it brews and its blaze fuel.
 */
public final class MenuHeaderClient {
    private static final long OPEN_GRACE_MILLIS = 1500L;
    private static final int TAB_WIDTH = 74;
    private static final int TAB_HEIGHT = 18;
    private static final int BACK = 0xE0201A16;
    private static final int EDGE = 0xFF6B5A44;
    private static final int BUBBLE = 0xFFB8E0FF;
    private static final int FUEL = 0xFFE8A33D;
    private static final int FULL_BREW_TICKS = 400;
    private static final int FULL_FUEL = 20;
    private static final long CLOSED_AFTER_MILLIS = 250L;
    private static volatile long lastScreenFrame;

    private MenuHeaderClient() {
    }

    /** Draws the tab above a container screen whose top-left corner is {@code left}, {@code top}. */
    public static void render(UiDraw draw, int left, int top, AbstractContainerMenu menu) {
        lastScreenFrame = System.currentTimeMillis();
        FxArgs args = HudWidgetClient.newest(HudWidgets.MENU_HEADER);
        if (args == null) {
            return;
        }
        int x = left + 4;
        int y = top - TAB_HEIGHT;
        draw.fill(x, y, x + TAB_WIDTH, y + TAB_HEIGHT + 1, BACK);
        draw.outline(x, y, TAB_WIDTH, TAB_HEIGHT + 1, EDGE);
        Id icon = args.id(HudWidgets.ICON_ID, null);
        if (icon != null) {
            draw.item(icon.toString(), null, x + 1, y + 1);
        }
        int bubbles = x + 19;
        if (menu instanceof BrewingStandMenu stand) {
            brewing(draw, bubbles, y + 2, stand.getBrewingTicks(), stand.getFuel());
        }
        int distance = (int) Math.round(args.number(HudWidgets.VALUE, 0.0D));
        String label = args.text(HudWidgets.LABEL, distance > 0 ? distance + "m" : "");
        if (!label.isEmpty()) {
            draw.text(label, x + TAB_WIDTH - 3 - draw.textWidth(label), y + 5, 0xFFE0D6C8, true);
        }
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

    /** Called each HUD frame: once no container screen has drawn for a moment, its header is dropped. */
    public static void tick() {
        if (System.currentTimeMillis() - lastScreenFrame > CLOSED_AFTER_MILLIS) {
            HudWidgetClient.dropOlder(HudWidgets.MENU_HEADER, OPEN_GRACE_MILLIS);
        }
    }
}
