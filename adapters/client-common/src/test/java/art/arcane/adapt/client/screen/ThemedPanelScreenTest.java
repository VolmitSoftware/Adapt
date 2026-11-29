package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.panel.NativePanelScreen;
import art.arcane.adapt.client.panel.PanelActions;
import art.arcane.adapt.client.panel.PanelScreens;
import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelDress;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelPaging;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileAction;
import art.arcane.adapt.client.protocol.TileHint;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiCharEvent;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.UiModifiers;
import art.arcane.adapt.client.ui.UiMouseButton;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.UiResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitDraw;
import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.TextField;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.platform.menu.ClickKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A dressed server menu as a themed page: which screen opens, how its rows fit, its tone and where its inputs go. */
class ThemedPanelScreenTest {
    static final UiSpriteCache SPRITES = new UiSpriteCache(new UiResources() {
        @Override
        public InputStream open(String id) {
            return ThemedPanelScreenTest.class.getResourceAsStream("/assets/" + id.replace(':', '/'));
        }

        @Override
        public int revision() {
            return 0;
        }
    });
    private static final int SESSION = 3;
    private static final int BACK = 45;
    private static final int PREVIOUS = 48;
    private static final int PAGE = 49;
    private static final int NEXT = 50;
    private static final UiModifiers NONE = UiModifiers.NONE;
    private static final String[] PLACES = {"Ancient City of the Deep Dark Below the Frozen Peaks", "Woodland Mansion",
            "Supercalifragilisticexpialidocious Waystone", "Trail Ruins", "Pillager Outpost on the Windswept Gravelly Hills",
            "Ocean Monument", "Stronghold", "Ruined Portal (Nether-side) next to the Basalt Deltas", "Desert Pyramid",
            "Igloo", "Jungle Temple overgrown with Cocoa", "Shipwreck", "Buried Treasure", "Mineshaft", "Swamp Hut",
            "Bastion Remnant Treasure Room", "Nether Fortress", "End City with its Ship", "Trial Chambers", "Village Plains",
            "Village Snowy", "Abandoned Copper-Lined Ventilation Shaft", "Witch Hut", "Ocean Ruins"};

    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    static PanelTile entry(int slot, String name, String value, String section, boolean glint) {
        return new PanelTile(slot, IconRef.item("minecraft:filled_map"), 1, name, List.of("§7" + name), glint, null, TileRole.ENTRY,
                section, value, null, List.of(new TileAction(ClickKind.LEFT, "Pin"), new TileAction(ClickKind.RIGHT, "Travel"),
                new TileAction(ClickKind.SHIFT_RIGHT, "Forget")));
    }

    static PanelTile navigation(int slot, String target) {
        return new PanelTile(slot, IconRef.item("minecraft:arrow"), 1, target, List.of(), false, TileHint.of(HintKind.NAVIGATION, target),
                TileRole.NAVIGATION, "", "", null, List.of(new TileAction(ClickKind.LEFT, "")));
    }

    static PanelTile header(int slot, String name, List<String> lore) {
        return new PanelTile(slot, IconRef.item("minecraft:book"), 1, name, lore, false, null, TileRole.HEADER, "", "", null, List.of());
    }

    static PanelTile action(int slot, String name, TileHint hint) {
        return new PanelTile(slot, IconRef.item("minecraft:compass"), 1, name, List.of("§7Searching"), false, hint, TileRole.ACTION, "",
                "", null, List.of(new TileAction(ClickKind.LEFT, "Search"), new TileAction(ClickKind.RIGHT, "Next type")));
    }

    static PanelTile setting(int slot, String name, TileHint hint) {
        return new PanelTile(slot, IconRef.item("minecraft:lever"), 1, name, List.of(), false, hint, TileRole.SETTING, "", "", null,
                List.of(new TileAction(ClickKind.LEFT, "Toggle")));
    }

    static PanelTile info(int slot, String name) {
        return new PanelTile(slot, IconRef.item("minecraft:map"), 1, name, List.of("§7Pin a place to see it here."), false, null,
                TileRole.INFO, "", "", null, List.of());
    }

    /** An Atlas-like page: a cover, a search and a new-waypoint control, {@code count} places in sections, paged. */
    static PanelView atlas(int revision, int count, PanelDress dress) {
        List<PanelTile> tiles = new ArrayList<>();
        tiles.add(header(4, "Explorer's Atlas", List.of("§7Biomes seen: 41", "§7Structures found: 12", "§7Waypoints: 6")));
        tiles.add(action(2, "Search", null));
        tiles.add(action(6, "New waypoint", new TileHint(HintKind.TEXT, "", true, List.of(), null, null, null)));
        for (int index = 0; index < count; index++) {
            String section = index < 2 ? "Pinned" : index < 8 ? "Waypoints" : "Structures";
            tiles.add(entry(9 + index, PLACES[index % PLACES.length], index % 3 == 0 ? "NE 1203" : "Overworld",
                    section, index < 2));
        }
        tiles.add(navigation(BACK, "back"));
        tiles.add(navigation(PREVIOUS, "previous"));
        tiles.add(navigation(PAGE, "page-info"));
        tiles.add(navigation(NEXT, "next"));
        return new PanelView(SESSION, revision, "Explorer's Atlas", 6, PanelLayout.LIST, new PanelPaging(1, 3, 90),
                List.of("Discovery"), tiles, dress);
    }

    static PanelDress dress(String theme) {
        return new PanelDress(theme, Map.of());
    }

    static final class Recorder implements PanelActions {
        final List<String> sent = new ArrayList<>();

        @Override
        public void click(int sessionId, int revision, int slot, ClickKind kind) {
            sent.add("click " + sessionId + " " + revision + " " + slot + " " + kind);
        }

        @Override
        public void input(int sessionId, int revision, int slot, String text) {
            sent.add("input " + sessionId + " " + revision + " " + slot + " " + text);
        }

        @Override
        public void closed(int sessionId) {
            sent.add("closed " + sessionId);
        }
    }

    private final Recorder actions = new Recorder();

    private ThemedPanelScreen open(ScreenFixture fixture, PanelView view) {
        PanelScreens screens = new PanelScreens(fixture.host, actions, fixture.clock.motion(), fixture.router);
        fixture.host.close();
        actions.sent.clear();
        screens.open(view);
        fixture.clock.advance(KitScreen.OPEN_MILLIS);
        fixture.render();
        return (ThemedPanelScreen) screens.current();
    }

    private static ScreenFixture fixture(int width, int height) {
        ScreenFixture fixture = new ScreenFixture(width, height, 2.0, PreviewSamples.catalog(), PreviewSamples.player(), true);
        fixture.draw = KitDraw.vanilla(width, height, 2.0).withSprites(SPRITES);
        return fixture;
    }

    private static void click(ScreenFixture fixture, UiNode node, UiMouseButton button, UiModifiers modifiers) {
        AdaptScreen screen = fixture.current();
        fixture.render();
        screen.reveal(node);
        fixture.render();
        UiMouseEvent event = new UiMouseEvent(node.bounds().centerX(), node.bounds().centerY(), button, modifiers);
        screen.mouseClicked(event);
        screen.mouseReleased(event);
        fixture.render();
    }

    @Test
    void aDressedListOrFormOpensAsAThemedPageAndEverythingElseStaysGeneric() {
        ScreenFixture fixture = fixture(480, 270);
        PanelScreens screens = new PanelScreens(fixture.host, actions, fixture.clock.motion(), fixture.router);
        screens.open(atlas(1, 4, dress("adapt:discovery")));
        assertInstanceOf(ThemedPanelScreen.class, screens.current());
        assertSame(fixture.router.current(), screens.current());
        screens.open(atlas(2, 4, dress("")));
        assertInstanceOf(ThemedPanelScreen.class, screens.current());

        PanelView undressed = atlas(1, 4, null);
        screens.open(new PanelView(9, 1, "Other", 6, PanelLayout.LIST, null, List.of(), undressed.tiles()));
        assertInstanceOf(NativePanelScreen.class, screens.current());
        PanelView grid = new PanelView(10, 1, "Grid", 6, PanelLayout.GRID, null, List.of(), undressed.tiles(), dress("adapt:discovery"));
        screens.open(grid);
        assertInstanceOf(NativePanelScreen.class, screens.current());
        screens.update(new PanelView(10, 2, "Grid", 6, PanelLayout.LIST, null, List.of(), undressed.tiles(), dress("adapt:discovery")));
        assertInstanceOf(ThemedPanelScreen.class, screens.current());
        assertEquals(2, screens.current().view().revision());
        screens.update(grid.withRevision(1));
        assertInstanceOf(ThemedPanelScreen.class, screens.current());
        screens.update(grid.withRevision(3));
        assertInstanceOf(NativePanelScreen.class, screens.current());
        assertTrue(actions.sent.isEmpty(), actions.sent.toString());
        screens.reset();
        assertNull(screens.current());
        assertTrue(actions.sent.isEmpty(), actions.sent.toString());
    }

    @Test
    void theBookWearsTheDressedSkillsKitOrThePlainBook() {
        ScreenFixture fixture = fixture(480, 270);
        ThemedPanelScreen dressed = open(fixture, atlas(1, 4, dress("adapt:discovery")));
        assertNotNull(dressed.pageTheme());
        assertEquals("discovery", dressed.pageTheme().lead().skill());
        ThemedPanelScreen plain = open(fixture, atlas(1, 4, dress("")));
        assertNull(plain.pageTheme());
        ThemedPanelScreen unknown = open(fixture, atlas(1, 4, dress("adapt:no_such_skill")));
        assertNull(unknown.pageTheme());
        fixture.router.themes().setEnabled(false);
        ThemedPanelScreen off = open(fixture, atlas(1, 4, dress("adapt:discovery")));
        assertNull(off.pageTheme());
    }

    @Test
    void rowsNeverOverlapAndNamesAreNeverCutAtEverySize() {
        int[][] sizes = {{427, 240}, {480, 270}, {640, 360}, {320, 200}};
        for (int[] size : sizes) {
            ScreenFixture fixture = fixture(size[0], size[1]);
            ThemedPanelScreen screen = open(fixture, atlas(1, PLACES.length, dress("adapt:discovery")));
            String where = size[0] + "x" + size[1] + " " + screen.breakpoint();
            int seen = 0;
            for (int leaf = 0; leaf < screen.leaves(); leaf++) {
                screen.turnTo(leaf);
                fixture.render();
                List<UiNode> shown = new ArrayList<>();
                shown.add(screen.identity());
                shown.addAll(screen.bodyNodes());
                shown.removeIf((UiNode node) -> !node.shown());
                for (int first = 0; first < shown.size(); first++) {
                    UiRect a = shown.get(first).bounds();
                    UiRect page = shown.get(first).parent().bounds();
                    assertTrue(a.y() >= page.y() && a.bottom() <= page.bottom() && a.right() <= page.right(),
                            where + " leaf " + leaf + ": " + shown.get(first).id() + " " + a + " leaves its page " + page);
                    for (int second = first + 1; second < shown.size(); second++) {
                        UiRect b = shown.get(second).bounds();
                        assertFalse(a.intersects(b), where + " leaf " + leaf + ": " + shown.get(first).id() + " " + a + " overlaps "
                                + shown.get(second).id() + " " + b);
                    }
                }
                for (UiNode node : shown) {
                    if (node instanceof PanelEntry entry) {
                        seen++;
                        assertWhole(where, entry, fixture.draw);
                    }
                }
            }
            assertEquals(PLACES.length, seen, where + " shows every entry once over its leaves");
        }
    }

    private static void assertWhole(String where, PanelEntry entry, KitDraw draw) {
        int width = entry.bounds().width();
        List<String> lines = entry.nameLines(width, draw);
        StringBuilder joined = new StringBuilder();
        for (String line : lines) {
            assertTrue(draw.textWidth(line) <= entry.textRoom(width) + 1, where + ": " + line + " is wider than its row");
            assertFalse(line.endsWith(LegacyText.ELLIPSIS), where + ": " + line + " is cut");
            joined.append(LegacyText.strip(line));
        }
        assertEquals(letters(entry.data().name()), letters(joined.toString()), where + ": name lost letters");
        assertTrue(entry.bounds().height() >= entry.preferredHeight(width, draw), where + ": " + entry.id() + " is squeezed");
    }

    private static String letters(String text) {
        return LegacyText.strip(text).replace(" ", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    @Test
    void aSpreadKeepsTheIdentityOnTheLeftAndTurnsTheEntriesOnTheRight() {
        ScreenFixture fixture = fixture(480, 270);
        ThemedPanelScreen screen = open(fixture, atlas(1, PLACES.length, dress("adapt:discovery")));
        assertTrue(screen.spread());
        assertTrue(screen.leaves() > 1);
        int left = screen.identity().bounds().x();
        for (int leaf = 0; leaf < screen.leaves(); leaf++) {
            screen.turnTo(leaf);
            fixture.render();
            assertTrue(screen.identity().shown());
            for (UiNode node : screen.bodyNodes()) {
                if (node.shown()) {
                    assertTrue(node.bounds().x() > left + 100, node.id() + " is not on the right page");
                }
            }
        }
        assertTrue(fixture.shows("leaf:next") || fixture.shows("leaf:previous"));
    }

    @Test
    void withoutAHeaderAShortListSharesTheSpreadsTwoPages() {
        ScreenFixture fixture = fixture(480, 270);
        List<PanelTile> anchors = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            anchors.add(entry(index, PLACES[index], "world 12, 70, 4", "", index == 0));
        }
        ThemedPanelScreen screen = open(fixture, new PanelView(SESSION, 1, "Rift Anchors", 1, PanelLayout.LIST, null, List.of("Rift"),
                anchors, dress("adapt:rift")));
        assertTrue(screen.spread());
        assertEquals(1, screen.leaves());
        int fold = screen.width() / 2;
        assertTrue(screen.entry(0).bounds().x() < fold);
        assertTrue(screen.entry(3).bounds().x() > fold);
    }

    @Test
    void aBalancedSpreadNeverEndsItsLeftPageOnAHeading() {
        ScreenFixture fixture = fixture(480, 270);
        List<PanelTile> tiles = new ArrayList<>();
        tiles.add(setting(3, "Fetch", TileHint.of(HintKind.TOGGLE, "ON")));
        tiles.add(entry(9, "Biscuit", "Guarding you", "Pets", false));
        tiles.add(entry(10, "Pepper", "Following", "Pets", false));
        ThemedPanelScreen screen = open(fixture, new PanelView(SESSION, 1, "Whistle", 2, PanelLayout.LIST, null, List.of(), tiles,
                dress("adapt:taming")));
        assertTrue(screen.spread());
        int fold = screen.width() / 2;
        UiNode heading = fixture.find("section:Pets");
        assertTrue((heading.bounds().x() < fold) == (screen.entry(9).bounds().x() < fold));
    }

    @Test
    void anOpenPageTurnsToTheNewToneWithoutReopening() {
        ScreenFixture fixture = fixture(480, 270);
        ThemedPanelScreen screen = open(fixture, atlas(1, 6, dress("adapt:discovery")));
        assertEquals(UiTheme.LIGHT.surface(), screen.theme().surface());
        PageTone.show(PageTone.DARK);
        screen.tick();
        fixture.render();
        assertSame(screen, fixture.current());
        assertEquals(UiTheme.DARK.surface(), screen.theme().surface());
        assertEquals(UiTheme.DARK.legacyColours()[0], screen.theme().legacyColours()[0]);
    }

    @Test
    void everyInputReachesTheServerAsTheChestWouldSendIt() {
        ScreenFixture fixture = fixture(480, 270);
        List<PanelTile> tiles = new ArrayList<>(atlas(1, 6, dress("adapt:discovery")).tiles());
        tiles.add(setting(30, "Fetch", TileHint.of(HintKind.TOGGLE, "ON")));
        PanelView view = new PanelView(SESSION, 1, "Explorer's Atlas", 6, PanelLayout.LIST, new PanelPaging(1, 3, 90),
                List.of("Discovery"), tiles, dress("adapt:discovery"));
        ThemedPanelScreen screen = open(fixture, view);

        PanelEntry entry = screen.entry(9);
        click(fixture, entry, UiMouseButton.LEFT, NONE);
        click(fixture, entry, UiMouseButton.RIGHT, NONE);
        click(fixture, entry, UiMouseButton.RIGHT, new UiModifiers(true, false, false, false));
        fixture.render();
        screen.render(fixture.draw, entry.bounds().centerX(), entry.bounds().centerY(), 0.0F);
        screen.keyPressed(new UiKeyEvent(UiKey.Q, NONE));
        click(fixture, screen.mark(2), UiMouseButton.LEFT, NONE);
        click(fixture, screen.mark(2), UiMouseButton.RIGHT, NONE);
        click(fixture, screen.control(30), UiMouseButton.LEFT, NONE);
        assertEquals(List.of("click 3 1 9 LEFT", "click 3 1 9 RIGHT", "click 3 1 9 SHIFT_RIGHT", "click 3 1 9 DROP", "click 3 1 2 LEFT",
                "click 3 1 2 RIGHT", "click 3 1 30 LEFT"), actions.sent);

        actions.sent.clear();
        click(fixture, screen.mark(6), UiMouseButton.LEFT, NONE);
        TextField field = assertInstanceOf(TextField.class, screen.editor().content());
        assertSame(field, screen.focused());
        "Home".codePoints().forEach((int c) -> screen.charTyped(new UiCharEvent(c, NONE)));
        screen.keyPressed(new UiKeyEvent(UiKey.ENTER, NONE));
        assertEquals(List.of("input 3 1 6 Home"), actions.sent);
        assertNull(screen.editor());

        actions.sent.clear();
        click(fixture, entry.moreButton(), UiMouseButton.LEFT, NONE);
        assertNotNull(screen.editor());
        UiNode forget = screen.editor().find("action:9:SHIFT_RIGHT");
        click(fixture, forget, UiMouseButton.LEFT, NONE);
        assertEquals(List.of("click 3 1 9 SHIFT_RIGHT"), actions.sent);

        actions.sent.clear();
        click(fixture, fixture.find("back"), UiMouseButton.LEFT, NONE);
        screen.keyPressed(new UiKeyEvent(UiKey.BACKSPACE, NONE));
        assertEquals(List.of("click 3 1 45 LEFT", "click 3 1 45 LEFT"), actions.sent);

        actions.sent.clear();
        screen.turnTo(screen.leaves() - 1);
        fixture.render();
        click(fixture, fixture.find("leaf:next"), UiMouseButton.LEFT, NONE);
        screen.turnTo(0);
        fixture.render();
        click(fixture, fixture.find("leaf:previous"), UiMouseButton.LEFT, NONE);
        assertEquals(List.of("click 3 1 50 LEFT", "click 3 1 48 LEFT"), actions.sent);

        actions.sent.clear();
        screen.keyPressed(new UiKeyEvent(UiKey.ESCAPE, NONE));
        assertEquals(List.of("closed 3"), actions.sent);
        assertNull(fixture.host.current());
    }

    @Test
    void theServersNextPageOpensOnItsFirstLeafAndItsPreviousOnItsLast() {
        ScreenFixture fixture = fixture(427, 240);
        ThemedPanelScreen screen = open(fixture, atlas(1, PLACES.length, dress("adapt:discovery")));
        assertFalse(screen.spread());
        int last = screen.leaves() - 1;
        screen.turnTo(last);
        fixture.render();
        click(fixture, fixture.find("leaf:next"), UiMouseButton.LEFT, NONE);
        screen.apply(atlas(2, PLACES.length, dress("adapt:discovery")));
        fixture.render();
        assertEquals(0, screen.leaf());
        click(fixture, fixture.find("leaf:previous"), UiMouseButton.LEFT, NONE);
        screen.apply(atlas(3, PLACES.length, dress("adapt:discovery")));
        fixture.render();
        assertEquals(screen.leaves() - 1, screen.leaf());
        assertEquals("2 / 3", screen.footLabel());
    }

    @Test
    void entriesShowTheirValueAndTheDressedBarAndAnInfoTileAloneIsTheEmptyState() {
        ScreenFixture fixture = fixture(480, 270);
        Map<Integer, Double> bars = new TreeMap<>();
        bars.put(10, 0.5);
        List<PanelTile> pets = List.of(entry(10, "Sir Barksalot the Third of the Northern Kennels", "Guard", "Pets", false),
                entry(11, "Tabby", "Hunter", "Pets", false));
        ThemedPanelScreen screen = open(fixture, new PanelView(SESSION, 1, "One Mind", 3, PanelLayout.LIST, null, List.of(), pets,
                new PanelDress("adapt:taming", bars)));
        PanelEntry withBar = screen.entry(10);
        PanelEntry without = screen.entry(11);
        assertTrue(withBar.preferredHeight(withBar.bounds().width(), fixture.draw)
                > without.preferredHeight(without.bounds().width(), fixture.draw));
        assertEquals(List.of("Guard"), withBar.valueLines(withBar.bounds().width(), fixture.draw));
        assertTrue(fixture.find("section:Pets").shown());

        ThemedPanelScreen empty = open(fixture, new PanelView(SESSION, 1, "Rift Anchors", 1, PanelLayout.LIST, null, List.of(),
                List.of(info(4, "No anchors yet")), dress("adapt:rift")));
        assertEquals(List.of(empty.emptyState()), empty.bodyNodes());
        assertEquals("No anchors yet", empty.emptyState().label());
        assertTrue(empty.emptyState().shown());
    }
}
