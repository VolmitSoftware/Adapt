package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerStyleTest {
    private static ClientLayer layer(String path, int value, int tint, Id item, LayerLook look) {
        return new ClientLayer(Id.adapt(path), value, tint, item, Long.MAX_VALUE, look);
    }

    @Test
    void undeclaredLayerDrawsNothingWhateverItsName() {
        LayerStyle style = LayerStyle.of(layer("swords/glow_cracks_bark", 4, 0x123456, null, LayerLook.NONE));

        assertEquals(LayerStyle.Shell.NONE, style.shell());
        assertNull(style.decal());
        assertFalse(style.carries());
        assertEquals(0, style.pipCount(4));
    }

    @Test
    void crackIsALocalDecalNotAShell() {
        LayerStyle style = LayerStyle.of(layer("tragoul/stuck_lance", 7, -1, null,
                LayerLook.crack(LayerLook.Anchor.CHEST)));

        assertEquals(LayerStyle.Shell.NONE, style.shell());
        assertEquals("minecraft:textures/block/destroy_stage_7.png", style.decal());
        assertEquals(LayerLook.Anchor.CHEST, style.anchor());
    }

    @Test
    void tintShellUsesTheDeclaredBlockAndServerTintKeepsAlpha() {
        LayerStyle style = LayerStyle.of(layer("axes/bark", 3, 0x123456, null,
                LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount()));

        assertEquals(LayerStyle.Shell.TEXTURE, style.shell());
        assertEquals("minecraft:textures/block/oak_log.png", style.texture());
        assertEquals(0xCC123456, style.color());
        assertEquals(3, style.pipCount(3));
    }

    @Test
    void itemLookCarriesOnlyWhenAnItemIsSent() {
        LayerLook back = LayerLook.item(LayerLook.Anchor.BACK);

        assertTrue(LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, Id.minecraft("shield"), back)).carries());
        assertFalse(LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, null, back)).carries());
        assertEquals(LayerStyle.Shell.NONE,
                LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, Id.minecraft("shield"), back)).shell());
    }

    @Test
    void pipsAreCappedAndAuraSwirls() {
        assertEquals(10, LayerStyle.of(layer("taming/orbit_orbs", 40, -1, null, LayerLook.pips(0x7FFFD4))).pipCount(40));
        assertEquals(LayerStyle.Shell.SWIRL,
                LayerStyle.of(layer("hunter/ember_aura", 0, -1, null, LayerLook.aura(0xFF7A2A))).shell());
    }

    @Test
    void coatUsesTheItemBlockTexture() {
        LayerStyle grass = LayerStyle.of(layer("decoy/packed", 0, -1, Id.minecraft("grass_block"), LayerLook.coat()));
        LayerStyle sand = LayerStyle.of(layer("decoy/packed", 0, -1, Id.minecraft("sand"), LayerLook.coat()));

        assertEquals("minecraft:textures/block/dirt.png", grass.texture());
        assertEquals("minecraft:textures/block/sand.png", sand.texture());
    }

    @Test
    void declaredLookIsFoundByItsId() {
        Id id = LayerLook.declare(Id.adapt("test/declared_mark"), LayerLook.crack(LayerLook.Anchor.HEAD));

        assertEquals(LayerLook.Kind.CRACK, LayerLook.of(id).kind());
        assertEquals(LayerLook.NONE, LayerLook.of(Id.adapt("test/never_declared")));
    }
}
