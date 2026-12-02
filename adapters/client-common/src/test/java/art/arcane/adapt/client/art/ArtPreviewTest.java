package art.arcane.adapt.client.art;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtPreviewTest {
    @Test
    void parsesACueWithLevelAndArguments() {
        ArtPreview.ParsedRequest parsed = ArtPreview.parse("cue stealth/void_step level=3 radius=4");
        assertEquals(ArtPreview.Kind.CUE, parsed.request().kind());
        assertEquals(Id.adapt("stealth/void_step"), parsed.request().id());
        assertEquals(3, parsed.request().level());
        assertEquals(Map.of("radius", "4"), parsed.request().args());
        assertNull(parsed.request().vanilla());
        assertFalse(parsed.loop());
    }

    @Test
    void parsesAPaletteSwapThatLoops() {
        ArtPreview.ParsedRequest parsed = ArtPreview.parse("palette adapt:agility crit every=5");
        assertEquals(ArtPreview.Kind.PALETTE, parsed.request().kind());
        assertEquals(Id.adapt("agility"), parsed.request().id());
        assertEquals(Id.minecraft("crit"), parsed.request().vanilla());
        assertTrue(parsed.loop());
        assertEquals(5, parsed.every());
    }

    @Test
    void rejectsUnknownKindsAndBadNumbers() {
        assertThrows(IllegalArgumentException.class, () -> ArtPreview.parse("sound adapt:x"));
        assertThrows(IllegalArgumentException.class, () -> ArtPreview.parse("particle ember level=0"));
        assertThrows(IllegalArgumentException.class, () -> ArtPreview.parse("palette agility"));
        assertThrows(IllegalArgumentException.class, () -> ArtPreview.parse("particle"));
    }

    @Test
    void reportsWhenNothingCanPlay() {
        assertEquals("Not an id: Bad:Id", ArtPreview.run("particle Bad:Id"));
    }
}
