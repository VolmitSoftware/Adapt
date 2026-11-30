package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.kit.UiContrast;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Golemancy guide in the client's book: the skill page's Guide button, the index, the pages and their gating. */
class GuideScreenTest {
    private static final Route.Guide INDEX = new Route.Guide(GuideSamples.SKILL, "");

    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    private static ScreenFixture fixture(int width, int height, double scale) {
        ScreenFixture fixture = new ScreenFixture(width, height, scale, GuideSamples.catalog(), GuideSamples.player(), true);
        fixture.state.acceptSkillGuides("Guide", List.of(GuideSamples.guide()));
        return fixture;
    }

    private static ScreenFixture fixture() {
        return fixture(480, 270, 2.0);
    }

    private static Route.Guide page(String id) {
        return new Route.Guide(GuideSamples.SKILL, id);
    }

    @Test
    void aSkillWithAGuideHasOneGuideButtonThatOpensTheIndex() {
        ScreenFixture fixture = fixture();
        fixture.open(new Route.Skill(GuideSamples.SKILL));
        assertTrue(fixture.shows(SkillScreen.GUIDE));
        assertEquals("Guide", fixture.find(SkillScreen.GUIDE).label());

        fixture.click(fixture.find(SkillScreen.GUIDE));

        assertInstanceOf(GuideScreen.class, fixture.current());
        assertEquals(INDEX, fixture.current().route());
    }

    @Test
    void aSkillWithoutAGuideHasNoGuideButton() {
        ScreenFixture fixture = fixture();
        fixture.open(new Route.Skill("agility"));
        assertFalse(fixture.shows(SkillScreen.GUIDE));
    }

    @Test
    void theGuideButtonFollowsTheGuidesTheServerSends() {
        ScreenFixture fixture = fixture();
        fixture.open(new Route.Skill(GuideSamples.SKILL));
        fixture.state.acceptSkillGuides("Guide", List.of());
        fixture.render();
        assertFalse(fixture.shows(SkillScreen.GUIDE));
        fixture.state.acceptSkillGuides("Anleitung", List.of(GuideSamples.guide()));
        fixture.render();
        assertTrue(fixture.shows(SkillScreen.GUIDE));
        assertEquals("Anleitung", fixture.find(SkillScreen.GUIDE).label());
    }

    @Test
    void theIndexListsEveryShownPageUnderItsSectionWithLockedPagesDimmed() {
        ScreenFixture fixture = fixture();
        GuideScreen screen = fixture.open(INDEX);
        Map<String, Boolean> locked = new HashMap<>();
        for (GuideView.Entry entry : GuideSamples.guide().entries()) {
            UiNode node = fixture.find("guide:page:" + entry.id());
            assertNotNull(node, entry.id());
            Map<String, String> state = new HashMap<>();
            node.describe(state);
            locked.put(entry.id(), Boolean.parseBoolean(state.get("locked")));
        }
        assertEquals(Map.of("build", false, "role", false, "gather", true, "crook", false, "blank-core", false, "gatherer-core", true,
                "blank-node", true, "unlocks", false), locked);
        GuideParts.Tile gather = (GuideParts.Tile) fixture.find("guide:page:gather");
        assertEquals("Unlocks with Gatherer Core I", gather.second());
        assertNotNull(gather.tooltip());
        assertEquals("", ((GuideParts.Tile) fixture.find("guide:page:build")).second());
        List<String> sections = new ArrayList<>();
        for (int index = 0; fixture.find("guide:section:" + index) != null; index++) {
            sections.add(fixture.find("guide:section:" + index).label());
        }
        assertEquals(List.of("How to", "Items", "Progress"), sections);
        assertEquals(8, shownOnSomeLeaf(fixture, screen, "guide:page:"));
    }

    @Test
    void picksOpenPagesAndBackReturnsToTheIndexThenTheSkill() {
        ScreenFixture fixture = fixture();
        fixture.open(INDEX);
        fixture.click(fixture.find("guide:page:crook"));
        assertEquals(page("crook"), fixture.current().route());
        assertEquals(List.of("Skills", "Golemancy", "Guide", "Artificer's Crook"), crumbs(fixture));

        fixture.key(UiKey.ESCAPE);
        assertEquals(INDEX, fixture.current().route());
        fixture.key(UiKey.ESCAPE);
        assertEquals(new Route.Skill(GuideSamples.SKILL), fixture.current().route());
    }

    @Test
    void enterOpensTheFocusedPage() {
        ScreenFixture fixture = fixture();
        GuideScreen screen = fixture.open(INDEX);
        screen.focus(fixture.find("guide:page:build"));
        fixture.key(UiKey.ENTER);
        assertEquals(page("build"), fixture.current().route());
    }

    @Test
    void aRecipePageDrawsTheRecipeAsTheAdaptationPagesDo() {
        ScreenFixture fixture = fixture();
        fixture.open(page("crook"));
        RecipeDiagram diagram = (RecipeDiagram) fixture.find("guide-recipe:0:0");
        assertNotNull(diagram);
        assertTrue(diagram.shown());
        assertFalse(diagram.locked());
        assertEquals(RecipeView.Kind.SHAPED, diagram.recipe().kind());
        RecipeDiagram.Slot out = (RecipeDiagram.Slot) fixture.find("guide-recipe:0:0:out");
        assertEquals("Artificer's Crook", out.tooltip().title());
        assertTrue(fixture.shows("guide:line:1"));
        assertFalse(fixture.shows("guide:unlock"));
    }

    @Test
    void stepsSetTheirItemsInSlotsInOrderWithAnArrowToTheResult() {
        ScreenFixture fixture = fixture();
        GuideScreen screen = fixture.open(page("build"));
        assertEquals(5, shownOnSomeLeaf(fixture, screen, "guide:"));
        RecipeDiagram.Slot blocks = (RecipeDiagram.Slot) fixture.find("guide:step:1:in:0");
        assertEquals(4, blocks.item().count());
        assertNull(fixture.find("guide:step:1:out"));
        RecipeDiagram.Slot core = (RecipeDiagram.Slot) fixture.find("guide:step:3:in:0");
        RecipeDiagram.Slot golem = (RecipeDiagram.Slot) fixture.find("guide:step:3:out");
        assertEquals("Blank Animus Core", core.tooltip().title());
        assertEquals("Iron Golem", golem.tooltip().title());
        UiNode step = fixture.find("guide:step:3");
        screen.reveal(step);
        fixture.render();
        assertTrue(core.bounds().y() > step.bounds().y(), "slots sit under the text");
        assertTrue(golem.bounds().x() >= core.bounds().right() + RecipeDiagram.ARROW_WIDTH, "the arrow stands between");
        assertTrue(step.bounds().contains(golem.bounds().x(), golem.bounds().bottom() - 1));
    }

    @Test
    void aRowNamesItsItemsInTooltips() {
        ScreenFixture fixture = fixture();
        fixture.open(page("blank-core"));
        List<String> names = new ArrayList<>();
        for (int index = 0; fixture.find("guide:row:1:item:" + index) != null; index++) {
            names.add(fixture.find("guide:row:1:item:" + index).tooltip().title());
        }
        assertEquals(List.of("Snow Golem", "Copper Golem", "Iron Golem", "Bone Golem"), names);
    }

    @Test
    void theRowsOfAPageShareOneLabelColumn() {
        ScreenFixture fixture = fixture();
        GuideScreen screen = fixture.open(page("unlocks"));
        Set<Integer> starts = new HashSet<>();
        for (int row = 0; row < 3; row++) {
            UiNode first = fixture.find("guide:row:" + row + ":item:0");
            screen.reveal(first);
            fixture.render();
            starts.add(first.bounds().x() - fixture.find("guide:row:" + row).bounds().x());
        }
        assertEquals(1, starts.size(), starts.toString());
    }

    @Test
    void aLockedPageShowsWhatUnlocksItOverItsContentVeiled() {
        ScreenFixture fixture = fixture();
        fixture.open(page("blank-node"));
        assertTrue(fixture.shows("guide:unlock"));
        assertEquals("Unlocks with Node Weaving I", fixture.find("guide:unlock").label());
        assertTrue(((RecipeDiagram) fixture.find("guide-recipe:0:0")).locked());
    }

    @Test
    void pagesFollowThePlayersLevelsLive() {
        ScreenFixture fixture = fixture();
        fixture.open(page("blank-node"));
        fixture.state.acceptPlayer(withLevel(GuideSamples.WEAVING, 1));
        fixture.render();
        assertFalse(fixture.shows("guide:unlock"));
        assertFalse(((RecipeDiagram) fixture.find("guide-recipe:0:0")).locked());

        fixture.open(INDEX);
        Map<String, String> state = new HashMap<>();
        fixture.find("guide:page:blank-node").describe(state);
        assertEquals("false", state.get("locked"));
    }

    @Test
    void aPageTwoLevelsAwayIsHiddenFromTheIndexAndWillNotOpen() {
        ScreenFixture fixture = fixture();
        GuideView.Entry far = new GuideView.Entry("far", "Items", RecipeView.Item.NONE, "Far", GuideSamples.IRON, 3, "Unlocks with Iron Frame III",
                List.of(new GuideView.Line("Far away.")));
        List<GuideView.Entry> entries = new ArrayList<>(GuideSamples.guide().entries());
        entries.add(far);
        fixture.state.acceptSkillGuides("Guide", List.of(new GuideView(GuideSamples.SKILL, entries)));
        fixture.open(INDEX);
        assertNull(fixture.find("guide:page:far"));

        fixture.open(page("far"));
        assertTrue(fixture.shows("notice"));
        assertEquals(ScreenText.UNAVAILABLE.text(), fixture.find("notice").label());
    }

    @Test
    void aFrameLeavesOutTheNameThePageTitleAlreadyGives() {
        ScreenFixture fixture = fixture();
        fixture.open(page("crook"));
        fixture.draw.calls().clear();
        fixture.render();
        UiNode frame = fixture.find("guide-recipe:0-frame:0");
        long named = fixture.draw.calls().stream().filter((String call) -> {
            if (!call.startsWith("text ")) {
                return false;
            }
            String[] at = call.substring(5, call.indexOf(' ', 5)).split(",");
            return frame.bounds().contains(Integer.parseInt(at[0]), Integer.parseInt(at[1]));
        }).count();
        assertEquals(0, named);
        assertTrue(fixture.shows("guide:title"));
    }

    @Test
    void aRunePageRunsOnToFurtherLeavesAndKeepsFourGolemsOnOneLine() {
        RecipeView.Item rune = new RecipeView.Item(art.arcane.adapt.client.view.IconRef.item("minecraft:amethyst_shard"), "Rune of Haste", "", 1,
                List.of());
        List<GuideView.Block> blocks = new ArrayList<>();
        for (int step = 1; step <= 3; step++) {
            blocks.add(new GuideView.Step(step, "Infuse the rune at an altar with these three items while it hums.",
                    List.of(rune, rune, rune), rune));
        }
        for (int line = 0; line < 14; line++) {
            blocks.add(new GuideView.Line("Golems that carry it move a little faster while they work near their nodes."));
        }
        GuideView.Row fits = (GuideView.Row) GuideSamples.guide().entries().get(4).blocks().get(1);
        blocks.add(fits);
        List<GuideView.Entry> entries = new ArrayList<>(GuideSamples.guide().entries());
        entries.add(new GuideView.Entry("rune", "Runes", rune, "Rune of Haste", "", 0, "", blocks));
        for (int[] size : new int[][] {{480, 270, 2}, {427, 240, 2}, {320, 180, 2}}) {
            ScreenFixture fixture = fixture(size[0], size[1], size[2]);
            fixture.state.acceptSkillGuides("Guide", List.of(new GuideView(GuideSamples.SKILL, entries)));
            GuideScreen screen = fixture.open(page("rune"));
            String where = size[0] + "x" + size[1];
            assertTrue(screen.leaves() > 1, where + ": the page runs past the spread");
            assertEquals(blocks.size(), shownOnSomeLeaf(fixture, screen, "guide:"), where);
            UiNode row = fixture.find("guide:row:" + (blocks.size() - 1));
            screen.reveal(row);
            fixture.render();
            Set<Integer> tops = new HashSet<>();
            for (UiNode slot : row.children()) {
                tops.add(slot.bounds().y());
            }
            assertEquals(1, tops.size(), where + " " + tops);
        }
    }

    @Test
    void aLongPageTurnsAndEveryBlockShowsOnSomeLeaf() {
        ScreenFixture fixture = fixture(320, 180, 2.0);
        GuideScreen screen = fixture.open(page("build"));
        assertTrue(screen.leaves() > 1, "a single small page turns");
        assertEquals(5, shownOnSomeLeaf(fixture, screen, "guide:"));
        screen.turnTo(0);
        fixture.render();
        assertTrue(fixture.shows("leaf:next"));
        fixture.key(UiKey.PAGE_DOWN);
        assertEquals(1, screen.leaf());
    }

    @Test
    void everyPageFitsItsTextInsideThePageAtEverySize() {
        for (int[] size : new int[][] {{480, 270, 2}, {427, 240, 2}, {640, 360, 3}, {320, 180, 2}}) {
            for (GuideView.Entry entry : GuideSamples.guide().entries()) {
                ScreenFixture fixture = fixture(size[0], size[1], size[2]);
                GuideScreen screen = fixture.open(page(entry.id()));
                for (int leaf = 0; leaf < screen.leaves(); leaf++) {
                    screen.turnTo(leaf);
                    fixture.render();
                    assertInside(screen.root(), screen, size[0] + "x" + size[1] + " " + entry.id() + " leaf " + leaf);
                }
            }
        }
    }

    @Test
    void theGuidesInksReadOnBothPapers() {
        for (PageTone tone : PageTone.values()) {
            PageTone.show(tone);
            UiTheme theme = UiTheme.current();
            int paper = theme.backdrop();
            int accent = Palette.accent(0x00AAAA);
            for (int ink : new int[] {theme.text(), theme.textMuted(), accent, Palette.lock()}) {
                assertTrue(UiContrast.ratio(UiContrast.over(ink, paper), paper) >= UiContrast.TEXT, tone + " ink " + Integer.toHexString(ink));
            }
        }
    }

    @Test
    void theOpenPageFollowsTheToneAndDescribesItself() {
        ScreenFixture fixture = fixture();
        GuideScreen screen = fixture.open(page("crook"));
        PageTone.show(PageTone.DARK);
        screen.tick();
        fixture.render();
        assertEquals(UiTheme.DARK.surface(), screen.theme().surface());
        Map<String, String> state = new HashMap<>();
        screen.describe(state);
        assertEquals("guide:golemancy:crook", state.get("route"));
        assertEquals("crook", state.get("page"));
    }

    private static PlayerView withLevel(String adaptationId, int level) {
        PlayerView player = GuideSamples.player();
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put(adaptationId, level);
        return new PlayerView(player.header(), player.skills(), levels, player.preferences(), player.access());
    }

    private static List<String> crumbs(ScreenFixture fixture) {
        List<String> labels = new ArrayList<>();
        UiNode crumbs = fixture.find("crumb");
        for (UiNode crumb : crumbs.children()) {
            labels.add(crumb.label());
        }
        return labels;
    }

    /** How many distinct nodes whose ids start with {@code prefix}, direct blocks of a page, show on some leaf. */
    private static int shownOnSomeLeaf(ScreenFixture fixture, AdaptScreen screen, String prefix) {
        Set<String> seen = new HashSet<>();
        for (int leaf = 0; leaf < screen.leaves(); leaf++) {
            screen.turnTo(leaf);
            fixture.render();
            for (UiNode sheet : screen.root().children().get(0).children()) {
                if (!"page".equals(sheet.kind()) || !sheet.shown()) {
                    continue;
                }
                for (UiNode block : sheet.children()) {
                    if (block.id().startsWith(prefix) && !block.id().equals("guide:title") && !block.id().equals("guide:unlock")) {
                        assertTrue(block.bounds().bottom() <= sheet.bounds().bottom(), block.id() + " runs off its page");
                        seen.add(block.id());
                    }
                }
            }
        }
        return seen.size();
    }

    /** Every shown block of the page lies within the page it is on. */
    private static void assertInside(UiNode root, AdaptScreen screen, String where) {
        for (UiNode sheet : root.children().get(0).children()) {
            if (!"page".equals(sheet.kind()) || !sheet.shown()) {
                continue;
            }
            for (UiNode block : sheet.children()) {
                if (block.visible() && !block.bounds().isEmpty()) {
                    assertTrue(block.bounds().x() >= sheet.bounds().x() && block.bounds().right() <= sheet.bounds().right()
                            && block.bounds().bottom() <= sheet.bounds().bottom(), where + ": " + block.id() + " " + block.bounds() + " outside "
                            + sheet.bounds());
                    for (UiNode child : block.children()) {
                        assertTrue(child.bounds().isEmpty() || child.bounds().right() <= sheet.bounds().right(),
                                where + ": " + child.id() + " runs off the page");
                    }
                }
            }
        }
    }
}
