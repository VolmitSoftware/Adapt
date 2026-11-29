package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.pack.text.PackInk;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackStacksTest {
    private static final SlotLook LOOK = SlotLook.of(Id.parse("adapt:pack/button"), "adapt:parchment", 0, PageTone.LIGHT);

    @Test
    void carrierSlotsDropEveryUnusedDefault() {
        List<String> unused = PackStacks.unused(MenuIcon.of(PackManifest.CARRIER, "Name", List.of()), LOOK);
        assertTrue(unused.containsAll(List.of("enchantable", "item_name", "swing_animation", "attack_animation", "interact_animation")));
        assertTrue(unused.contains("lore"));
        assertTrue(unused.contains("tooltip_display"));
        assertTrue(unused.contains("max_stack_size"));
    }

    @Test
    void carrierSlotsKeepWhatTheyShow() {
        MenuIcon icon = MenuIcon.of(PackManifest.CARRIER, "Name", List.of("line")).withAmount(5);
        List<String> unused = PackStacks.unused(icon, SlotLook.hidden(Id.parse("adapt:pack/blank")));
        assertFalse(unused.contains("lore"));
        assertFalse(unused.contains("tooltip_display"));
        assertFalse(unused.contains("max_stack_size"));
    }

    @Test
    void otherSlotsKeepTheirDefaults() {
        assertTrue(PackStacks.unused(MenuIcon.of(PackManifest.CARRIER, "Name", List.of()), null).isEmpty());
        assertTrue(PackStacks.unused(MenuIcon.of(Id.minecraft("diamond_sword"), "Name", List.of()), LOOK).isEmpty());
    }

    @Test
    void plainSlotsKeepTheirMarkup() {
        assertEquals("<red>Hi", PackStacks.text("<red>Hi", null));
        assertEquals("<red>Hi", PackStacks.text("<red>Hi", SlotLook.of(null, null, SlotLook.VANILLA_SHADOW, PageTone.LIGHT)));
    }

    @Test
    void packFramesWriteInTheTextInk() {
        assertEquals(PackInk.tooltip("\u00a7aHi"), PackStacks.text("\u00a7aHi", LOOK));
    }

    @Test
    void darkFramesWriteInTheDarkTextInk() {
        SlotLook dark = SlotLook.of(Id.parse("adapt:pack/button"), "adapt:dark/parchment", 0, PageTone.DARK);
        String expected = PageTone.call(PageTone.DARK, () -> PackInk.tooltip("0/0 Power"));
        assertEquals(expected, PackStacks.text("0/0 Power", dark));
        assertFalse(expected.equals(PackStacks.text("0/0 Power", LOOK)));
    }

    @Test
    void titlesKeepFontAndColourPerRun() {
        Component title = PackStacks.title(List.of(new TitleRun("adapt:page", "", TitleRun.PLAIN), new TitleRun("minecraft:default", "Skills", 0x3F2A14)));
        assertEquals("Skills", title.getString());
        assertEquals(2, title.getSiblings().size());
        Style art = title.getSiblings().get(0).getStyle();
        Style text = title.getSiblings().get(1).getStyle();
        assertEquals(new FontDescription.Resource(Identifier.parse("adapt:page")), art.getFont());
        assertEquals(TextColor.fromRgb(0xFFFFFF), art.getColor());
        assertEquals(new FontDescription.Resource(Identifier.parse("minecraft:default")), text.getFont());
        assertEquals(TextColor.fromRgb(0x3F2A14), text.getColor());
    }
}
