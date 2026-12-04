package art.arcane.adapt.client.marks;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarkTextTest {
    private static final Map<String, String> LANGUAGE = Map.of("enchantment.minecraft.protection", "Protection",
            "enchantment.minecraft.thorns", "Thorns");
    private static final UnaryOperator<String> TRANSLATE = (String key) -> LANGUAGE.getOrDefault(key, key);

    @Test
    void translationTagsBecomeTheClientLanguageName() {
        assertEquals("Protection 4\nThorns 1",
                MarkText.local("<lang:enchantment.minecraft.protection> 4\n<lang:enchantment.minecraft.thorns> 1", TRANSLATE));
    }

    @Test
    void sectionColoursSurvive() {
        assertEquals("§7x§d3", MarkText.local("§7x§d3", TRANSLATE));
    }

    @Test
    void plainTextIsKept() {
        assertEquals("zombie", MarkText.local("zombie", TRANSLATE));
    }
}
