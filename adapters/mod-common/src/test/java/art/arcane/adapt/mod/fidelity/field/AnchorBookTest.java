package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnchorBookTest {
    private static final Id CHANNEL = Id.adapt("chronos/time_bottle");

    private final AnchorBook<String> book = new AnchorBook<>();

    @Test
    void placingTheSameKeyReplaces() {
        assertNull(book.put(CHANNEL, "a", "first", 0L, 0));
        assertEquals("first", book.put(CHANNEL, "a", "second", 1L, 0));
        assertEquals("second", book.get(CHANNEL, "a"));
        assertEquals(1, book.size());
    }

    @Test
    void lifetimeEndsOnTime() {
        book.put(CHANNEL, "short", "short", 10L, 5);
        book.put(CHANNEL, "forever", "forever", 10L, 0);
        assertTrue(book.expire(14L).isEmpty());
        assertEquals(List.of("short"), book.expire(15L));
        assertNull(book.get(CHANNEL, "short"));
        assertEquals("forever", book.get(CHANNEL, "forever"));
    }

    @Test
    void removeOnlyTakesTheSameAnchor() {
        String first = new String("first");
        book.put(CHANNEL, "a", first, 0L, 0);
        book.put(CHANNEL, "a", "second", 0L, 0);
        assertFalse(book.remove(CHANNEL, "a", first, 1L));
        assertTrue(book.remove(CHANNEL, "a", "second", 1L));
        assertTrue(book.isEmpty());
    }

    @Test
    void removedChannelRefusesOlderAnchors() {
        book.put(CHANNEL, "a", "a", 3L, 0);
        book.put(Id.adapt("other"), "b", "b", 3L, 0);
        assertEquals(List.of("a"), book.removeAll(CHANNEL, 7L));
        assertFalse(book.admits(CHANNEL, "a", 7L));
        assertFalse(book.admits(CHANNEL, "a", 2L));
        assertTrue(book.admits(CHANNEL, "a", 8L));
        assertTrue(book.admits(Id.adapt("other"), "b", 0L));
        assertSame("b", book.get(Id.adapt("other"), "b"));
    }

    @Test
    void removedKeyRefusesOlderAnchorsUntilReplaced() {
        book.put(CHANNEL, "a", "a", 3L, 0);
        book.put(CHANNEL, "b", "b", 3L, 0);
        assertTrue(book.remove(CHANNEL, "a", "a", 9L));
        assertFalse(book.admits(CHANNEL, "a", 3L));
        assertTrue(book.admits(CHANNEL, "b", 3L));
        book.put(CHANNEL, "a", "again", 9L, 0);
        assertTrue(book.admits(CHANNEL, "a", 9L));
    }

    @Test
    void placingInTheRemovalTickIsAdmitted() {
        book.removeAll(CHANNEL, 5L);
        book.put(CHANNEL, "a", "a", 5L, 0);
        assertTrue(book.admits(CHANNEL, "a", 5L));
        assertFalse(book.admits(CHANNEL, "a", 4L));
    }
}
