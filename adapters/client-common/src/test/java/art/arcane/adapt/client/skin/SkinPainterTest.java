package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.hud.HudPaint;
import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.FakeResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitDraw;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinPainterTest {
    private static final String KIT = SkinPainter.ROOT + "golemancy/";
    private static final String LABEL = "Long label text";

    private static FakeResources art() {
        FakeResources resources = new FakeResources();
        for (String folder : List.of(KIT, KIT + "dark/")) {
            resources.put(folder + "page.png", FakeResources.png(32, 32))
                    .put(folder + "page.json", FakeResources.text("{\"border\": 10}"))
                    .put(folder + "panel.png", FakeResources.png(12, 12))
                    .put(folder + "panel.json", FakeResources.text("{\"border\": 4}"));
            for (String piece : List.of("well", "store", "button", "button_hover", "rim")) {
                resources.put(folder + piece + ".png", FakeResources.png(18, 18));
            }
        }
        return resources.put(SkinPainter.ROOT + "ghost/core.png", FakeResources.png(16, 16));
    }

    private static SkinView view(String kit) {
        MenuSkin skin = MenuSkin.builder("golemancy:golem", kit)
                .cell(0, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.PLAIN, "core"))
                .cell(1, MenuSkin.Cell.of(MenuSkin.Role.BUTTON))
                .cell(2, MenuSkin.Cell.of(MenuSkin.Role.NONE))
                .cell(9, new MenuSkin.Cell(MenuSkin.Role.STORE, MenuSkin.Tone.ACTIVE, ""))
                .label(2, 1, 2, LABEL, MenuSkin.Tone.PLAIN, MenuSkin.Align.RIGHT)
                .field(4, 1, 3)
                .build();
        return new SkinView(5, 2, skin, List.of(new SkinView.SkinField(skin.fields().getFirst(), "Bob")));
    }

    private static KitDraw draw() {
        return new KitDraw().withSprites(new UiSpriteCache(art()));
    }

    private static SkinView grown(int rows) {
        MenuSkin.Builder skin = MenuSkin.builder("crafting:backpack", "golemancy");
        for (int slot = 0; slot < 54; slot++) {
            skin.cell(slot, MenuSkin.Cell.of(slot < rows * 9 ? MenuSkin.Role.STORE : MenuSkin.Role.ABSENT));
        }
        return new SkinView(8, 6, skin.build(), List.of());
    }

    @Test
    void aSixRowWindowIsDrawnAsTheRowsItsSkinShowsAndFollowsEachUpdate() {
        SkinPainter painter = new SkinPainter(grown(1), SkinPlan.Window.chest(6), "Backpack", PageTone.LIGHT);
        assertEquals(SkinPlan.Window.chest(1), painter.window());
        assertEquals(SkinPlan.Window.chest(1).height(), painter.steps().height());

        painter.apply(grown(3));
        assertEquals(SkinPlan.Window.chest(3), painter.window());
        assertFalse(painter.blankAt(SkinPlan.CHEST_X, SkinPlan.CHEST_Y + 36, 16, 16));

        painter.apply(grown(2));
        assertEquals(SkinPlan.Window.chest(2), painter.window());
    }

    @Test
    void aDispenserSkinDrawsItsStoresOverTheThreeByThreeSlotsAndBlanksOnlyItsOwnCells() {
        MenuSkin skin = MenuSkin.builder("crafting:backpack", "golemancy").panel(0, 0, 3, 3, "")
                .cell(0, MenuSkin.Cell.of(MenuSkin.Role.STORE)).cell(8, MenuSkin.Cell.of(MenuSkin.Role.STORE))
                .cell(4, MenuSkin.Cell.of(MenuSkin.Role.NONE)).build();
        SkinPainter painter = new SkinPainter(new SkinView(3, 3, skin, List.of()), SkinPlan.Window.DISPENSER, "Backpack", PageTone.LIGHT);
        KitDraw draw = draw();

        painter.paintBack(draw, 100, 50, -1);

        List<String> blits = draw.calls("blit");
        assertTrue(blits.contains("blit " + KIT + "store.png 161,66 18x18"), blits.toString());
        assertTrue(blits.contains("blit " + KIT + "store.png 197,102 18x18"), blits.toString());
        assertTrue(blits.contains("blit " + KIT + "store.png 107,133 18x18"), blits.toString());
        assertTrue(painter.blankAt(80, 35, 16, 16));
        assertFalse(painter.blankAt(62, 17, 16, 16));
        assertFalse(painter.blankAt(26, 18, 16, 16));
    }

    @Test
    void backPassDrawsTheKitArtAtThePlanPositions() {
        KitDraw draw = draw();
        new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT).paintBack(draw, 100, 50, -1);
        List<String> blits = draw.calls("blit");
        assertTrue(blits.contains("blit " + KIT + "well.png 107,67 18x18"), blits.toString());
        assertTrue(blits.contains("blit " + SkinPainter.ROOT + "ghost/core.png 108,68 16x16"), blits.toString());
        assertTrue(blits.contains("blit " + KIT + "button.png 125,67 18x18"), blits.toString());
        assertTrue(blits.contains("blit " + KIT + "rim.png 107,85 18x18"), blits.toString());
        assertTrue(blits.getFirst().startsWith("blit " + KIT + "page.png 96,46 "), blits.getFirst());
    }

    @Test
    void hoveredButtonShowsItsHoverArt() {
        KitDraw draw = draw();
        new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT).paintBack(draw, 0, 0, 1);
        assertTrue(draw.calls("blit").contains("blit " + KIT + "button_hover.png 25,17 18x18"));
        assertFalse(draw.calls("blit").contains("blit " + KIT + "button.png 25,17 18x18"));
    }

    @Test
    void kitWithoutArtFallsBackAndDarkPaperUsesDarkArt() {
        KitDraw draw = draw();
        new SkinPainter(view("nosuchkit"), SkinPlan.Window.chest(2), "Golem", PageTone.DARK).paintBack(draw, 0, 0, -1);
        assertTrue(draw.calls("blit").contains("blit " + KIT + "dark/well.png 7,17 18x18"), draw.calls("blit").toString());
    }

    @Test
    void frontPassRedrawsOnlyHiddenCellsAboveTheItems() {
        SkinPainter painter = new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT);
        assertTrue(painter.hides(0));
        assertFalse(painter.hides(1));
        KitDraw draw = draw();
        painter.paintFront(draw, 0, 0, -1);
        List<String> calls = draw.calls();
        assertEquals("pushPose", calls.getFirst());
        assertEquals("nextLayer", calls.get(1));
        assertEquals("popPose", calls.getLast());
        List<String> blits = draw.calls("blit");
        assertEquals(List.of("blit " + KIT + "well.png 7,17 18x18", "blit " + SkinPainter.ROOT + "ghost/core.png 8,18 16x16"), blits);
    }

    @Test
    void textIsClippedAndAlignedInItsCells() {
        KitDraw draw = draw();
        new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT).paintFront(draw, 100, 50, -1);
        String shown = HudPaint.fit(draw, LABEL, (2 * SkinPlan.CELL) - 2);
        int right = 100 + SkinPlan.cellX(2) + 1 + (2 * SkinPlan.CELL) - 2;
        String expected = "text " + (right - draw.textWidth(shown)) + "," + (50 + SkinPlan.textY(1)) + " " + shown;
        assertTrue(draw.calls("text").contains(expected), draw.calls("text").toString());
        assertTrue(draw.calls("text").contains("text " + (100 + SkinPlan.CHEST_X) + "," + (50 + SkinPlan.TITLE_Y) + " Golem"));
    }

    @Test
    void aLongLabelWrapsOverTheFreeRowBelowItAndStaysInItsWidth() {
        String question = "Release Brick the iron golem? Its cores and runes drop where it stands and its name is lost";
        MenuSkin skin = MenuSkin.builder("golemancy:confirm", "golemancy")
                .label(0, 0, 9, question, MenuSkin.Tone.PLAIN, MenuSkin.Align.CENTER)
                .cell(19, MenuSkin.Cell.of(MenuSkin.Role.BUTTON))
                .build();
        KitDraw draw = draw();
        new SkinPainter(new SkinView(5, 3, skin, List.of()), SkinPlan.Window.chest(3), "", PageTone.LIGHT).paintFront(draw, 0, 0, -1);
        List<String> lines = draw.calls("text");
        int width = (9 * SkinPlan.CELL) - 2;
        assertEquals(3, lines.size(), lines.toString());
        StringBuilder shown = new StringBuilder();
        for (int line = 0; line < lines.size(); line++) {
            String[] parts = lines.get(line).split(" ", 3);
            String text = parts[2];
            int x = Integer.parseInt(parts[1].split(",")[0]);
            int y = Integer.parseInt(parts[1].split(",")[1]);
            assertEquals(SkinPlan.textY(0) + (line * SkinPlan.LINE_PITCH), y, lines.toString());
            assertTrue(draw.textWidth(text) <= width && x >= SkinPlan.cellX(0) + 1, lines.toString());
            shown.append(line == 0 ? "" : " ").append(text);
        }
        assertTrue(shown.toString().endsWith("...") && question.startsWith(shown.substring(0, shown.length() - 3).trim()),
                shown.toString());
    }

    @Test
    void fieldsCoverTheCellsAfterTheirButtonAndCarryTheServerText() {
        SkinPainter painter = new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT);
        assertEquals(List.of(new SkinPainter.FieldBox(13, 98, 36, 34, 16, "Bob")), painter.fields());
        KitDraw draw = draw();
        painter.paintFront(draw, 0, 0, -1);
        assertTrue(draw.calls("fill 98,36,132,52 ").size() == 1, draw.calls("fill").toString());
        assertTrue(draw.calls("fill 80,36,").isEmpty(), draw.calls("fill").toString());
    }

    @Test
    void aOneCellFieldKeepsItsOnlyCell() {
        MenuSkin skin = MenuSkin.builder("golemancy:node", "golemancy").field(4, 1, 1).build();
        SkinView view = new SkinView(5, 2, skin, List.of(new SkinView.SkinField(skin.fields().getFirst(), "")));
        SkinPainter painter = new SkinPainter(view, SkinPlan.Window.chest(2), "Node", PageTone.LIGHT);
        assertEquals(List.of(new SkinPainter.FieldBox(13, 80, 36, 16, 16, "")), painter.fields());
    }

    @Test
    void placeholderInkIsTheKitIdleGreyForTheTone() {
        SkinPainter painter = new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT);
        assertEquals(SkinPlan.tint(MenuSkin.Tone.IDLE, PageTone.LIGHT), painter.fieldHint());
        painter.tone(PageTone.DARK);
        assertEquals(SkinPlan.tint(MenuSkin.Tone.IDLE, PageTone.DARK), painter.fieldHint());
    }

    @Test
    void toneChangePlansAgainWithTheNewInk() {
        SkinPainter painter = new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT);
        int light = painter.fieldInk();
        painter.tone(PageTone.DARK);
        assertEquals(PageTone.DARK, painter.tone());
        assertEquals(SkinPlan.ink(SkinPlan.Ink.TEXT, PageTone.DARK), painter.fieldInk());
        assertFalse(light == painter.fieldInk());
        assertEquals(SkinPlan.plan(painter.view().skin(), 2, "Golem", painter.view().skin().cells(), PageTone.DARK), painter.steps());
    }

    @Test
    void hiddenItemsAreCoveredWithPaperAndBackgroundCellsTakeNoHover() {
        SkinPainter painter = new SkinPainter(view("golemancy"), SkinPlan.Window.chest(2), "Golem", PageTone.LIGHT);
        KitDraw draw = draw();
        painter.paintFront(draw, 0, 0, -1);
        String page = Integer.toHexString(SkinPlan.papers(PageTone.LIGHT).getFirst());
        assertTrue(draw.calls().contains("fill 8,18,24,34 " + page), draw.calls("fill").toString());
        assertTrue(draw.calls().contains("fill 44,18,60,34 " + page), draw.calls("fill").toString());
        assertTrue(draw.calls().indexOf("fill 44,18,60,34 " + page) > draw.calls().indexOf("nextLayer"));

        assertTrue(painter.blankAt(44, 18, 16, 16));
        assertFalse(painter.blankAt(8, 18, 16, 16));
        assertFalse(painter.blankAt(44, 18, 18, 18));
        assertFalse(painter.blankAt(45, 18, 16, 16));
        assertFalse(painter.blankAt(44, 18 + (2 * SkinPlan.CELL), 16, 16));
    }
}
