package art.arcane.adapt.client;

import art.arcane.adapt.api.input.KeyModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShiftChordTest {
    @Test
    void onlyOpenSkillsDefaultsToShift() {
        assertEquals(KeyModifier.SHIFT, AdaptKey.OPEN_SKILLS.binding().key().modifier());
        assertEquals(KeyModifier.NONE, AdaptKey.OPEN_HUD_EDITOR.binding().key().modifier());
        assertEquals(KeyModifier.NONE, AdaptKey.TOGGLE_HUD.binding().key().modifier());
    }

    @Test
    void clientKeysShareTheAdaptCategory() {
        for (AdaptKey key : AdaptKey.values()) {
            assertEquals("adapt:main", key.binding().category().toString());
            assertEquals("key.adapt." + key.id().path(), key.binding().nameKey());
        }
    }

    @Test
    void aChordFiresOnlyWithItsModifierAndThePlainKeyYieldsToIt() {
        assertTrue(ShiftChord.selects(KeyModifier.SHIFT, true, false, false, false));
        assertFalse(ShiftChord.selects(KeyModifier.SHIFT, false, false, false, false));
        assertFalse(ShiftChord.selects(KeyModifier.NONE, true, false, false, true));
        assertTrue(ShiftChord.selects(KeyModifier.NONE, false, false, false, false));
    }
}
