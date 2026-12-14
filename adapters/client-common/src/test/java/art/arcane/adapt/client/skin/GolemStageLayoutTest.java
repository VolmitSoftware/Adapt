package art.arcane.adapt.client.skin;

import art.arcane.adapt.api.internal.SkinData;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemStageLayoutTest {
    private static final int CONTAINER = 45;
    private static final List<String> BODIES = List.of("iron", "copper", "frost", "bone");

    @Test
    void everyPartTheServerCanSendGetsItsOwnRectangleInsideTheWindow() {
        int checked = 0;
        for (String body : BODIES) {
            for (int runes = 0; runes <= 9; runes++) {
                for (int extras = 0; extras < 16; extras++) {
                    Map<Integer, String> parts = parts(body, runes, (extras & 1) != 0, (extras & 2) != 0, (extras & 4) != 0, (extras & 8) != 0);
                    GolemStageLayout layout = GolemStageLayout.of(parts, body, CONTAINER);
                    String state = body + " runes=" + runes + " extras=" + extras;
                    assertClean(layout, parts, state);
                    assertTrue(layout.sections().stream().noneMatch((GolemStageLayout.Section section) ->
                            section.group() == GolemStageLayout.Group.MORE), state);
                    checked++;
                }
            }
        }
        assertEquals(BODIES.size() * 10 * 16, checked);
    }

    @Test
    void theMainPageIsNoTallerThanABigChest() {
        GolemStageLayout layout = GolemStageLayout.of(parts("iron", 9, true, true, true, true), "iron", CONTAINER);
        assertTrue(layout.stage().height() <= SkinPlan.Window.chest(6).height());
        assertEquals(GolemStageLayout.WIDTH, layout.stage().width());
    }

    @Test
    void theStatusLineHoldsTheLongestWorkStatus() {
        GolemStageLayout layout = GolemStageLayout.of(parts("iron", 3, false, false, false, false), "iron", CONTAINER);
        assertTrue(GolemStageLayout.textWidth("Learn this golem core to enable work") <= layout.status().width());
    }

    @Test
    void partsTheLayoutDoesNotKnowGoToAVisibleRowAboveTheInventory() {
        Map<Integer, String> parts = parts("iron", 3, false, false, false, false);
        parts.put(40, "golem-telescope");
        parts.put(41, "golem-rune-x");
        GolemStageLayout layout = GolemStageLayout.of(parts, "iron", CONTAINER);

        assertClean(layout, parts, "unknown parts");
        GolemStageLayout.Section more = layout.sections().getLast();
        assertEquals(GolemStageLayout.Group.MORE, more.group());
        assertEquals(List.of(40, 41), more.slots());
        assertTrue(layout.stage().inventoryY() > more.panel().y() + more.panel().height());
        assertTrue(layout.stage().height() > SkinPlan.Window.chest(5).height());
    }

    @Test
    void slotsWithoutAPartAndSlotsPastTheContainerAreHidden() {
        Map<Integer, String> parts = new LinkedHashMap<>(Map.of(4, "golem-mode", 50, "golem-release"));
        GolemStageLayout layout = GolemStageLayout.of(parts, "iron", CONTAINER);

        assertNotNull(layout.stage().slots().get(4));
        assertNull(layout.stage().slots().get(50));
        assertNull(layout.stage().slots().get(0));
    }

    @Test
    void theSkinsSlotEntriesNameTheParts() {
        MenuSkin skin = MenuSkin.builder(SkinData.GOLEM, "golemancy").data(SkinData.slot(4), "golem-mode")
                .data(SkinData.slot(18), "golem-core-0").data("slot.x", "ignored").data(SkinData.GOLEM_BODY, "iron").build();

        assertEquals(Map.of(4, "golem-mode", 18, "golem-core-0"), SkinData.parts(skin));
    }

    @Test
    void aStageIsOnlyMadeForTheGolemsMainPage() {
        assertNotNull(SkinStage.of(MenuSkin.builder(SkinData.GOLEM, "golemancy").build(), "Iron Golem", CONTAINER, (int slot) -> null));
        assertNull(SkinStage.of(MenuSkin.builder(SkinData.GOLEM + "/carried", "golemancy").build(), "Carried", 36, (int slot) -> null));
        assertNull(SkinStage.of(MenuSkin.builder("golemancy:node", "golemancy").build(), "Node", CONTAINER, (int slot) -> null));
    }

    private static void assertClean(GolemStageLayout layout, Map<Integer, String> parts, String state) {
        StageLayout stage = layout.stage();
        int width = stage.width();
        int height = stage.height();
        List<GolemStageLayout.Box> taken = new ArrayList<>();
        taken.add(GolemStageLayout.NAME);
        taken.add(GolemStageLayout.PORTRAIT_WELL);
        taken.add(GolemStageLayout.HEALTH_TEXT);
        taken.add(GolemStageLayout.HEALTH_BAR);
        taken.add(GolemStageLayout.MODE_NAME);
        taken.add(layout.status());
        taken.add(new GolemStageLayout.Box(stage.inventoryX() - 1, stage.inventoryY() - 1, 9 * SkinPlan.CELL,
                stage.hotbarY() + SkinPlan.CELL - stage.inventoryY()));
        for (GolemStageLayout.Section section : layout.sections()) {
            taken.add(section.headingBox());
            assertTrue(section.panel().inside(0, 0, width, height), state + " panel " + section.group());
        }
        for (Map.Entry<Integer, String> part : parts.entrySet()) {
            StageLayout.Spot spot = stage.slots().get(part.getKey());
            assertNotNull(spot, state + " " + part.getValue());
            if (part.getKey() == layout.bodySlot()) {
                assertTrue(GolemStageLayout.Box.well(spot).inside(GolemStageLayout.PORTRAIT_WELL.x(), GolemStageLayout.PORTRAIT_WELL.y(),
                        GolemStageLayout.PORTRAIT_WELL.x() + GolemStageLayout.PORTRAIT_WELL.width(),
                        GolemStageLayout.PORTRAIT_WELL.y() + GolemStageLayout.PORTRAIT_WELL.height()), state + " body");
                continue;
            }
            taken.add(GolemStageLayout.Box.well(spot));
        }
        for (int index = 0; index < taken.size(); index++) {
            GolemStageLayout.Box box = taken.get(index);
            assertTrue(box.inside(0, 0, width, height), state + " outside: " + box);
            for (int other = index + 1; other < taken.size(); other++) {
                assertFalse(box.overlaps(taken.get(other)), state + " overlap: " + box + " " + taken.get(other));
            }
        }
        assertTrue(GolemStageLayout.PANEL.inside(0, 0, width, height), state);
    }

    /** The parts the main page shows for {@code body} with the given state, in slot order as the server numbers them. */
    private static Map<Integer, String> parts(String body, int runes, boolean secondCore, boolean masterwork, boolean essence,
                                              boolean pack) {
        List<String> ids = new ArrayList<>(List.of("golem-body", "golem-mode", "golem-combat", "golem-channel", "golem-home"));
        if (!"bone".equals(body)) {
            ids.add("golem-chest");
        }
        ids.add("golem-core-0");
        if (secondCore) {
            ids.add("golem-core-1");
        }
        if (masterwork) {
            ids.add("golem-masterwork");
        }
        ids.add("golem-carried");
        if ("iron".equals(body)) {
            ids.add("golem-colossus");
        } else if ("frost".equals(body)) {
            ids.add("golem-snow-trail");
        }
        if (essence) {
            ids.add("golem-essence");
        }
        if (pack) {
            ids.add("golem-pack");
        }
        ids.add("golem-release");
        ids.add("golem-guide");
        for (int index = 0; index < runes; index++) {
            ids.add("golem-rune-" + index);
        }
        Map<Integer, String> parts = new LinkedHashMap<>();
        for (int slot = 0; slot < ids.size(); slot++) {
            parts.put(slot, ids.get(slot));
        }
        return parts;
    }
}
