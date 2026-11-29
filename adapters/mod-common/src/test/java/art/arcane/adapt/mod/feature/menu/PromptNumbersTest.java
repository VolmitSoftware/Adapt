package art.arcane.adapt.mod.feature.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PromptNumbersTest {
    @Test
    void wholeNumbersFormatWithoutFraction() {
        assertEquals("5", PromptNumbers.format(5.0));
        assertEquals("-3", PromptNumbers.format(-3.0));
        assertEquals("2.5", PromptNumbers.format(2.5));
    }

    @Test
    void indexAcceptsOnlyKnownIds() {
        assertEquals(0, PromptNumbers.index("0", 3));
        assertEquals(2, PromptNumbers.index("2", 3));
        assertEquals(-1, PromptNumbers.index("3", 3));
        assertEquals(-1, PromptNumbers.index("-1", 3));
        assertEquals(-1, PromptNumbers.index("x", 3));
    }
}
