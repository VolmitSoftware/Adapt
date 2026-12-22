package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each built-in palette tints its sprites in the skill's material colour, so no two skills share one. */
class PaletteMaterialTest {
    @Test
    void everyPaletteColourIsItsSkillsMaterial() throws IOException {
        Set<Rgb> seen = new HashSet<>();
        for (SkillMaterial material : SkillMaterial.values()) {
            Palette.Sheet sheet = Palette.parse(read(material.skill()));
            assertEquals(material.primary(), sheet.color(), material.name());
            assertTrue(seen.add(sheet.color()), material.name() + " shares its palette colour");
        }
    }

    @Test
    void theBannedSwapTintsAreGone() throws IOException {
        Palette.Sheet taming = Palette.parse(read(Id.adapt("taming")));
        Palette.Sheet hunter = Palette.parse(read(Id.adapt("hunter")));
        Palette.Sheet blocking = Palette.parse(read(Id.adapt("blocking")));

        assertEquals(SkillMaterial.TAMING_HIDE, taming.swaps().get(Id.minecraft("composter")).tint());
        assertEquals(SkillMaterial.HUNTER_HIDE, hunter.swaps().get(Id.minecraft("happy_villager")).tint());
        assertEquals(SkillMaterial.HUNTER_BLOOD, hunter.swaps().get(Id.minecraft("angry_villager")).tint());
        assertEquals(SkillMaterial.BLOCKING_GLASS, blocking.swaps().get(Id.minecraft("wax_on")).tint());
    }

    private static String read(Id skill) throws IOException {
        String path = "/assets/adapt/adapt_fx/palette/" + skill.path() + ".json";
        try (InputStream stream = PaletteMaterialTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
