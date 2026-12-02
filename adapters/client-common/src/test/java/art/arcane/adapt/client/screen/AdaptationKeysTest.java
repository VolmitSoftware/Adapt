package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiMouseButton;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.UiRect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An adaptation page lists the bindings that activate it, rebinds one on the next key press and resets it. */
class AdaptationKeysTest {
    private final FakeBook book = new FakeBook();
    private ScreenFixture fixture;

    @BeforeEach
    void setUp() {
        ScreenRouter.keys(book);
        fixture = new ScreenFixture();
    }

    @AfterEach
    void tearDown() {
        ScreenRouter.keys(null);
    }

    @Test
    void aPageListsItsBindingsAndRebindsOnTheNextKey() {
        fixture.open(new Route.Adaptation("rift-gate"));
        assertTrue(fixture.shows("heading:keys"));
        assertTrue(fixture.shows("keys:row:adapt:rift/gate"));
        assertEquals("Swap Hands", fixture.find("keys:key:adapt:rift/gate").label());
        assertFalse(((Button) fixture.find("keys:key:adapt:rift/gate")).alert());

        fixture.click(fixture.find("keys:key:adapt:rift/gate"));
        assertEquals(ScreenText.PRESS_KEY.text(), fixture.find("keys:key:adapt:rift/gate").label());
        assertTrue(fixture.key(UiKey.G));
        assertEquals(List.of("adapt:rift/gate"), book.bound);
        assertEquals("G", fixture.find("keys:key:adapt:rift/gate").label());

        fixture.click(fixture.find("keys:reset:adapt:rift/gate"));
        assertEquals(List.of("adapt:rift/gate"), book.reset);
        assertEquals("Swap Hands", fixture.find("keys:key:adapt:rift/gate").label());
    }

    @Test
    void aModifierKeyReleasedAloneBindsOnItsOwn() {
        book.modifierHeld = true;
        fixture.open(new Route.Adaptation("rift-gate"));
        fixture.click(fixture.find("keys:key:adapt:rift/gate"));
        assertTrue(fixture.key(UiKey.G));
        assertEquals(ScreenText.PRESS_KEY.text(), fixture.find("keys:key:adapt:rift/gate").label());
        assertTrue(fixture.release(UiKey.G));
        assertEquals(List.of("adapt:rift/gate"), book.bound);
        assertEquals("Left Shift", fixture.find("keys:key:adapt:rift/gate").label());
    }

    @Test
    void aMouseButtonBindsWhileARowWaits() {
        fixture.open(new Route.Adaptation("rift-gate"));
        fixture.click(fixture.find("keys:key:adapt:rift/gate"));
        fixture.click(fixture.find("keys:key:adapt:rift/gate"), UiMouseButton.RIGHT);
        assertEquals(List.of("adapt:rift/gate"), book.bound);
        assertEquals("Right Button", fixture.find("keys:key:adapt:rift/gate").label());
    }

    @Test
    void escapeStopsWaitingWithoutBinding() {
        fixture.open(new Route.Adaptation("rift-gate"));
        fixture.click(fixture.find("keys:key:adapt:rift/gate"));
        assertTrue(fixture.key(UiKey.ESCAPE));
        assertTrue(book.bound.isEmpty());
        assertEquals("Swap Hands", fixture.find("keys:key:adapt:rift/gate").label());
        assertEquals(new Route.Adaptation("rift-gate"), fixture.current().route());
    }

    @Test
    void aKeyAnotherBindingOfTheSkillHoldsIsDrawnAsAConflict() {
        book.conflict = true;
        fixture.open(new Route.Adaptation("rift-gate"));
        assertTrue(((Button) fixture.find("keys:key:adapt:rift/gate")).alert());
    }

    @Test
    void theResetShowsOnlyWhileTheKeyIsOffItsDefault() {
        fixture.open(new Route.Adaptation("rift-gate"));
        assertFalse(fixture.shows("keys:reset:adapt:rift/gate"));
        fixture.click(fixture.find("keys:key:adapt:rift/gate"));
        fixture.key(UiKey.G);
        assertTrue(fixture.shows("keys:reset:adapt:rift/gate"));
        UiRect key = fixture.find("keys:key:adapt:rift/gate").bounds();
        UiRect reset = fixture.find("keys:reset:adapt:rift/gate").bounds();
        UiRect cooldown = fixture.find("keys:cooldown:adapt:rift/gate").bounds();
        assertTrue(key.right() < reset.x());
        assertTrue(reset.right() < cooldown.x());
    }

    @Test
    void theKeyAndItsCooldownStayInsideTheRow() {
        book.name = "A binding with a name far too long for half of one book page";
        fixture.open(new Route.Adaptation("rift-gate"));
        UiRect row = fixture.find("keys:row:adapt:rift/gate").bounds();
        UiRect name = fixture.find("keys:name:adapt:rift/gate").bounds();
        UiRect key = fixture.find("keys:key:adapt:rift/gate").bounds();
        UiRect cooldown = fixture.find("keys:cooldown:adapt:rift/gate").bounds();
        assertTrue(cooldown.right() <= row.right());
        assertTrue(key.right() < cooldown.x());
        assertTrue(name.right() < key.x());
        assertTrue(name.x() >= row.x());
    }

    @Test
    void aPageWithoutBindingsShowsNoKeys() {
        book.owner = "nothing";
        fixture.open(new Route.Adaptation("rift-gate"));
        assertFalse(fixture.shows("heading:keys"));
    }

    private static final class FakeBook implements KeyBook {
        private final List<String> bound = new ArrayList<>();
        private final List<String> reset = new ArrayList<>();
        private String owner = "rift-gate";
        private String key = "Swap Hands";
        private String name = "Rift Gate";
        private boolean conflict;
        private boolean modifierHeld;

        @Override
        public List<Entry> entries() {
            return List.of(entry());
        }

        @Override
        public List<Entry> entries(String page) {
            return page.equals(owner) ? List.of(entry()) : List.of();
        }

        private Entry entry() {
            return new Entry("adapt:rift/gate", "Agility", name, key, key.equals("Swap Hands"), conflict);
        }

        @Override
        public boolean bindPressed(String id) {
            if (modifierHeld) {
                return false;
            }
            bound.add(id);
            key = "G";
            return true;
        }

        @Override
        public boolean bindReleased(String id) {
            if (!modifierHeld) {
                return false;
            }
            bound.add(id);
            key = "Left Shift";
            return true;
        }

        @Override
        public boolean bindMouse(String id, UiMouseButton button) {
            bound.add(id);
            key = button == UiMouseButton.RIGHT ? "Right Button" : "Left Button";
            return true;
        }

        @Override
        public void reset(String id) {
            reset.add(id);
            key = "Swap Hands";
        }
    }
}
