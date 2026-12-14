package art.arcane.adapt.client.skin;

import art.arcane.adapt.api.internal.SkinData;
import art.arcane.adapt.client.hud.HudMotion;
import art.arcane.adapt.client.hud.HudPaint;
import art.arcane.adapt.client.screen.ScreenText;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiNineSlice;
import art.arcane.adapt.client.ui.UiTexture;
import art.arcane.adapt.client.ui.kit.UiEase;
import art.arcane.adapt.client.ui.kit.UiMotion;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * The golem menu's main page as its own screen, laid out by {@link GolemStageLayout} and drawn with the golemancy kit:
 * page, panels, wells and buttons as the skinned chest draws them, the body as a 3x pixel portrait, a health bar and
 * the golem's state as text. Opening, health, items landing and button hovers move on frame time through
 * {@link GolemStageMotion}.
 */
final class GolemStage implements SkinStage {
    private static final String ITEM_ART = "adapt:textures/item/";
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int TRACK_ALPHA = 0x40;
    private static final float PULSE_GROWTH = 0.3F;

    private final String title;
    private final int containerSlots;
    private final IntFunction<Object> holding;
    private final GolemStageMotion motion;
    private MenuSkin skin;
    private GolemStageLayout layout;
    private int[] tracked = new int[0];
    private double shownHealth;

    /** {@code holding} answers what a container slot holds, null when empty, compared with {@code equals}. */
    GolemStage(MenuSkin skin, String title, int containerSlots, IntFunction<Object> holding, UiMotion motion) {
        this.title = SkinPlan.plain(Objects.requireNonNull(title, "title"));
        this.containerSlots = containerSlots;
        this.holding = Objects.requireNonNull(holding, "holding");
        this.motion = new GolemStageMotion(motion);
        apply(skin);
    }

    @Override
    public StageLayout layout() {
        return layout.stage();
    }

    GolemStageLayout golemLayout() {
        return layout;
    }

    @Override
    public void apply(MenuSkin next) {
        skin = Objects.requireNonNull(next, "next");
        GolemStageLayout placed = layout;
        layout = GolemStageLayout.of(SkinData.parts(next), data(SkinData.GOLEM_BODY), containerSlots);
        List<Integer> holders = new ArrayList<>();
        for (Integer slot : layout.stage().slots().keySet()) {
            MenuSkin.Cell cell = next.cells().get(slot);
            if (slot != layout.bodySlot() && cell != null && (cell.role() == MenuSkin.Role.SOCKET || cell.role() == MenuSkin.Role.STORE)) {
                holders.add(slot);
            }
        }
        tracked = holders.stream().mapToInt(Integer::intValue).toArray();
        if (placed != null && !placed.stage().equals(layout.stage())) {
            motion.rebase();
        }
    }

    @Override
    public void paintBack(UiDraw draw, int left, int top, int hoveredSlot, PageTone tone) {
        String folder = SkinPainter.folder(draw, skin.kit(), tone);
        StageLayout stage = layout.stage();
        nineSlice(draw, folder + SkinPlan.PAGE, left - SkinPlan.PAGE_MARGIN, top - SkinPlan.PAGE_MARGIN,
                stage.width() + (2 * SkinPlan.PAGE_MARGIN), stage.height() + (2 * SkinPlan.PAGE_MARGIN));
        GolemStageLayout.Box panel = GolemStageLayout.PANEL;
        nineSlice(draw, folder + SkinPlan.PANEL, left + panel.x(), top + panel.y(), panel.width(), panel.height());
        for (GolemStageLayout.Section section : layout.sections()) {
            GolemStageLayout.Box box = section.panel();
            nineSlice(draw, folder + SkinPlan.PANEL, left + box.x(), top + box.y(), box.width(), box.height());
        }
        portraitWell(draw, folder, left, top);
        for (Map.Entry<Integer, StageLayout.Spot> entry : stage.slots().entrySet()) {
            if (entry.getKey() != layout.bodySlot()) {
                cell(draw, folder, entry.getKey(), entry.getValue(), left, top, hoveredSlot, tone);
            }
        }
        pulses(draw, folder, left, top, tone);
        UiTexture store = draw.sprites().texture(folder + SkinPlan.STORE + ".png");
        for (int index = 0; index < 4 * 9; index++) {
            int row = index / 9;
            int x = left + stage.inventoryX() - 1 + ((index % 9) * SkinPlan.CELL);
            int y = top + (row < 3 ? stage.inventoryY() + (row * SkinPlan.CELL) : stage.hotbarY()) - 1;
            SkinPainter.blit(draw, store, x, y, SkinPlan.CELL, SkinPlan.CELL, OPAQUE_WHITE);
        }
        healthBar(draw, left, top, tone);
    }

    @Override
    public void paintFront(UiDraw draw, int left, int top, int hoveredSlot, PageTone tone) {
        String folder = SkinPainter.folder(draw, skin.kit(), tone);
        int paper = SkinPlan.papers(tone).get(1);
        draw.pushPose();
        draw.nextLayer();
        draw.depth(SkinPainter.FRONT_DEPTH);
        for (Map.Entry<Integer, StageLayout.Spot> entry : layout.stage().slots().entrySet()) {
            MenuSkin.Cell cell = skin.cells().get(entry.getKey());
            if (entry.getKey() == layout.bodySlot() || cell == null || cell.ghost().isEmpty()) {
                continue;
            }
            int x = left + entry.getValue().x();
            int y = top + entry.getValue().y();
            draw.fill(x, y, x + 16, y + 16, paper);
            cell(draw, folder, entry.getKey(), entry.getValue(), left, top, hoveredSlot, tone);
            SkinPainter.blit(draw, draw.sprites().texture(SkinPainter.ROOT + SkinPlan.GHOST + cell.ghost() + ".png"), x, y, 16, 16,
                    (SkinPlan.GHOST_ALPHA << 24) | (SkinPlan.ink(SkinPlan.Ink.TEXT, tone) & 0xFFFFFF));
        }
        GolemStageLayout.Box portrait = GolemStageLayout.PORTRAIT;
        draw.fill(left + portrait.x(), top + portrait.y(), left + portrait.x() + portrait.width(), top + portrait.y() + portrait.height(), paper);
        portraitWell(draw, folder, left, top);
        UiTexture body = portrait(draw);
        if (body != null) {
            draw.blit(body, left + portrait.x(), top + portrait.y(), portrait.width(), portrait.height(), 0, 0, body.width(), body.height());
        }
        text(draw, title, GolemStageLayout.NAME, left, top, SkinPlan.ink(SkinPlan.Ink.TITLE, tone), MenuSkin.Align.LEFT);
        for (GolemStageLayout.Section section : layout.sections()) {
            text(draw, section.heading(), section.headingBox(), left, top, SkinPlan.ink(SkinPlan.Ink.HEADING, tone), MenuSkin.Align.LEFT);
        }
        long maximum = number(SkinData.GOLEM_MAX_HEALTH);
        if (maximum > 0) {
            text(draw, Math.round(shownHealth) + "/" + maximum, GolemStageLayout.HEALTH_TEXT, left, top,
                    SkinPlan.ink(SkinPlan.Ink.TEXT, tone), MenuSkin.Align.CENTER);
        }
        if (layout.modeSlot() >= 0) {
            text(draw, data(SkinData.GOLEM_MODE_NAME), GolemStageLayout.MODE_NAME, left, top, SkinPlan.ink(SkinPlan.Ink.TEXT, tone),
                    MenuSkin.Align.LEFT);
        }
        String status = dormant() ? ScreenText.GOLEM_DORMANT.text() : data(SkinData.GOLEM_STATUS);
        text(draw, status, layout.status(), left, top, SkinPlan.tint(state(), tone), MenuSkin.Align.CENTER);
        float open = motion.open();
        if (open < 1.0F) {
            StageLayout stage = layout.stage();
            draw.fill(left, top, left + stage.width(), top + stage.height(), UiEase.fade(SkinPlan.papers(tone).get(0), 1.0F - open));
        }
        draw.popPose();
    }

    /** A ring of the slot's rim that grows out and fades where an item just landed. */
    private void pulses(UiDraw draw, String folder, int left, int top, PageTone tone) {
        motion.track(tracked, holding);
        UiTexture rim = draw.sprites().texture(folder + SkinPlan.RIM + ".png");
        if (rim == null) {
            return;
        }
        int colour = SkinPlan.tint(MenuSkin.Tone.ACTIVE, tone);
        for (int slot : tracked) {
            float progress = motion.pulse(slot);
            StageLayout.Spot spot = layout.stage().slots().get(slot);
            if (progress < 0.0F || spot == null) {
                continue;
            }
            float scale = 1.0F + (PULSE_GROWTH * UiEase.outCubic(progress));
            float alpha = 1.0F - (float) HudMotion.easeInCubic(progress);
            int half = SkinPlan.CELL / 2;
            draw.pushPose();
            draw.translate(left + spot.x() - 1 + half, top + spot.y() - 1 + half);
            draw.scale(scale, scale);
            SkinPainter.blit(draw, rim, -half, -half, SkinPlan.CELL, SkinPlan.CELL, UiEase.fade(colour, alpha));
            draw.popPose();
        }
    }

    /** What the golem's state reads as: dormant, badly hurt, working, or resting. */
    MenuSkin.Tone state() {
        if (dormant()) {
            return MenuSkin.Tone.IDLE;
        }
        long maximum = number(SkinData.GOLEM_MAX_HEALTH);
        if (maximum > 0 && number(SkinData.GOLEM_HEALTH) * 4L <= maximum) {
            return MenuSkin.Tone.WARNING;
        }
        return data(SkinData.GOLEM_STATUS).isEmpty() ? MenuSkin.Tone.IDLE : MenuSkin.Tone.ACTIVE;
    }

    /** The body's 16x16 art: the body icon when the packs have one, else its dormant item. */
    private UiTexture portrait(UiDraw draw) {
        String body = data(SkinData.GOLEM_BODY);
        if (body.isEmpty()) {
            return null;
        }
        for (String name : new String[] {"golemancy-ui-body-" + body, "golemancy-body-" + body, "golemancy-dormant-" + body,
                "golemancy-dormant-" + body + "-0"}) {
            UiTexture texture = draw.sprites().texture(ITEM_ART + name + ".png");
            if (texture != null) {
                return texture;
            }
        }
        return null;
    }

    private void healthBar(UiDraw draw, int left, int top, PageTone tone) {
        long maximum = number(SkinData.GOLEM_MAX_HEALTH);
        if (maximum <= 0) {
            return;
        }
        GolemStageLayout.Box bar = GolemStageLayout.HEALTH_BAR;
        int x = left + bar.x();
        int y = top + bar.y();
        int ink = SkinPlan.ink(SkinPlan.Ink.TEXT, tone);
        draw.fill(x, y, x + bar.width(), y + bar.height(), (TRACK_ALPHA << 24) | (ink & 0xFFFFFF));
        shownHealth = motion.health(Math.max(0L, Math.min(maximum, number(SkinData.GOLEM_HEALTH))));
        int span = bar.width() - 2;
        double reach = span * shownHealth / maximum;
        int filled = (int) reach;
        MenuSkin.Tone fill = state() == MenuSkin.Tone.IDLE && !dormant() ? MenuSkin.Tone.ACTIVE : state();
        int colour = SkinPlan.tint(fill, tone);
        if (filled > 0) {
            draw.fill(x + 1, y + 1, x + 1 + filled, y + bar.height() - 1, colour);
        }
        float edge = (float) (reach - filled);
        if (edge > 0.0F && filled < span) {
            draw.fill(x + 1 + filled, y + 1, x + 2 + filled, y + bar.height() - 1, UiEase.fade(colour, edge));
        }
    }

    private void portraitWell(UiDraw draw, String folder, int left, int top) {
        GolemStageLayout.Box well = GolemStageLayout.PORTRAIT_WELL;
        SkinPainter.blit(draw, draw.sprites().texture(folder + SkinPlan.WELL + ".png"), left + well.x(), top + well.y(), well.width(),
                well.height(), OPAQUE_WHITE);
    }

    /** A slot's piece as the skinned chest draws it, with its rim; a slot that only shows a fact sits in a well too. */
    private void cell(UiDraw draw, String folder, int slot, StageLayout.Spot spot, int left, int top, int hoveredSlot, PageTone tone) {
        MenuSkin.Cell cell = skin.cells().get(slot);
        MenuSkin.Role role = cell == null ? MenuSkin.Role.SHOW : cell.role();
        String piece = switch (role) {
            case SOCKET, SHOW -> SkinPlan.WELL;
            case STORE -> SkinPlan.STORE;
            case BUTTON -> SkinPlan.BUTTON;
            default -> null;
        };
        int x = left + spot.x() - 1;
        int y = top + spot.y() - 1;
        if (piece != null) {
            SkinPainter.blit(draw, draw.sprites().texture(folder + piece + ".png"), x, y, SkinPlan.CELL, SkinPlan.CELL, OPAQUE_WHITE);
        }
        if (role == MenuSkin.Role.BUTTON) {
            float hover = motion.hover(slot, slot == hoveredSlot);
            if (hover > 0.0F) {
                SkinPainter.blit(draw, draw.sprites().texture(folder + SkinPainter.BUTTON_HOVER + ".png"), x, y, SkinPlan.CELL, SkinPlan.CELL,
                        UiEase.fade(OPAQUE_WHITE, hover));
            }
        }
        if (cell != null && cell.tone() != MenuSkin.Tone.PLAIN && !SkinPlan.background(cell)) {
            SkinPainter.blit(draw, draw.sprites().texture(folder + SkinPlan.RIM + ".png"), x, y, SkinPlan.CELL, SkinPlan.CELL,
                    SkinPlan.tint(cell.tone(), tone));
        }
    }

    private static void nineSlice(UiDraw draw, String piece, int x, int y, int width, int height) {
        UiNineSlice slice = draw.sprites().nineSlice(piece + ".png");
        if (slice != null) {
            SkinPainter.nineSlice(draw, slice, x, y, width, height, OPAQUE_WHITE);
        }
    }

    private static void text(UiDraw draw, String text, GolemStageLayout.Box box, int left, int top, int colour, MenuSkin.Align align) {
        if (text.isEmpty()) {
            return;
        }
        String shown = HudPaint.fit(draw, text, box.width());
        int width = draw.textWidth(shown);
        int x = switch (align) {
            case CENTER -> box.x() + ((box.width() - width) / 2);
            case RIGHT -> box.x() + box.width() - width;
            default -> box.x();
        };
        draw.text(shown, left + x, top + box.y(), colour, false);
    }

    private boolean dormant() {
        return Boolean.parseBoolean(data(SkinData.GOLEM_DORMANT));
    }

    private String data(String key) {
        return skin.data().getOrDefault(key, "");
    }

    private long number(String key) {
        try {
            return Long.parseLong(data(key));
        } catch (NumberFormatException missing) {
            return 0L;
        }
    }
}
