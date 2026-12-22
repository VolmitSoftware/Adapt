package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LayerStyleTest {
    private static ClientLayer layer(String path, int value, int tint, Id item, LayerLook look) {
        return new ClientLayer(Id.adapt(path), value, tint, item, Long.MAX_VALUE, look);
    }

    @Test
    void undeclaredLayerDrawsNothingWhateverItsName() {
        LayerStyle style = LayerStyle.of(layer("swords/glow_cracks_bark", 4, 0x123456, null, LayerLook.NONE));

        assertEquals(LayerStyle.Shell.NONE, style.shell());
        assertNull(style.decal());
        assertNull(style.item());
        assertEquals(0, style.pipCount(4));
    }

    @Test
    void insetIsAFlushDecalOfItsOwnTextureWithNoShell() {
        LayerStyle style = LayerStyle.of(layer("golemancy/filigree", 0, -1, null,
                LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_filigree"), 0xFFFFFFFF)));

        assertEquals(LayerStyle.Shell.NONE, style.shell());
        assertEquals("adapt:textures/fx/golem_filigree.png", style.decal());
        assertEquals(LayerLook.Anchor.CHEST, style.anchor());
        assertEquals(0xFFFFFFFF, style.color());
    }

    @Test
    void insetTakesTheServerTint() {
        LayerStyle style = LayerStyle.of(layer("golemancy/cores", 0, 0x40D8C8, null,
                LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_twin_cores"), 0xFFFFFFFF)));

        assertEquals(0xFF40D8C8, style.color());
    }

    @Test
    void skinShellRedrawsTheModelWithTheTextureForTheBodysMainArm() {
        LayerStyle style = LayerStyle.of(layer("crafting/hand_wraps", 80, -1, null,
                LayerLook.skin(Id.adapt("fx/crafting/hand_wrap"))));

        assertEquals(LayerStyle.Shell.SIDED, style.shell());
        assertEquals("adapt:textures/fx/crafting/hand_wrap_right.png", style.texture(false));
        assertEquals("adapt:textures/fx/crafting/hand_wrap_left.png", style.texture(true));
        assertEquals(0, style.pipCount(80));
    }

    @Test
    void theFirstPersonArmDrawsEachSkinLayerInTheTextureForThatArm() {
        List<ClientLayer> layers = List.of(
                layer("crafting/hand_wraps", 80, -1, null, LayerLook.skin(Id.adapt("fx/crafting/hand_wrap"))),
                layer("axes/bark", 0, -1, null, LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44)),
                layer("swords/none", 0, -1, null, LayerLook.NONE));

        List<LayerStyle.ArmSkin> right = LayerStyle.armSkins(layers, true);
        List<LayerStyle.ArmSkin> left = LayerStyle.armSkins(layers, false);

        assertEquals(List.of("adapt:textures/fx/crafting/hand_wrap_right.png"), right.stream().map(LayerStyle.ArmSkin::texture).toList());
        assertEquals(List.of("adapt:textures/fx/crafting/hand_wrap_left.png"), left.stream().map(LayerStyle.ArmSkin::texture).toList());
        assertEquals(0xFFFFFFFF, right.getFirst().color());
    }

    @Test
    void noSkinLayerLeavesTheFirstPersonArmAlone() {
        List<ClientLayer> layers = List.of(layer("axes/bark", 0, -1, null, LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44)));

        assertEquals(List.of(), LayerStyle.armSkins(layers, true));
    }

    @Test
    void anUnsidedShellIgnoresTheMainArm() {
        LayerStyle style = LayerStyle.of(layer("axes/bark", 0, -1, null, LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44)));

        assertEquals(style.texture(), style.texture(true));
        assertEquals(style.texture(), style.texture(false));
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
    void itemLookCarriesTheSentItemOrElseItsDeclaredOne() {
        LayerLook back = LayerLook.item(LayerLook.Anchor.BACK);
        LayerLook barbs = LayerLook.item(LayerLook.Anchor.BACK, Id.minecraft("arrow"));

        assertEquals(Id.minecraft("shield"),
                LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, Id.minecraft("shield"), back)).item());
        assertNull(LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, null, back)).item());
        assertEquals(Id.minecraft("arrow"), LayerStyle.of(layer("taming/barbs", 2, -1, null, barbs)).item());
        assertEquals(Id.minecraft("spectral_arrow"),
                LayerStyle.of(layer("taming/barbs", 2, -1, Id.minecraft("spectral_arrow"), barbs)).item());
        assertEquals(LayerStyle.Shell.NONE,
                LayerStyle.of(layer("pickaxe/slung_shield", 0, -1, Id.minecraft("shield"), back)).shell());
    }

    @Test
    void pipsAreCapped() {
        assertEquals(10, LayerStyle.of(layer("taming/orbit_orbs", 40, -1, null, LayerLook.pips(0x7FFFD4))).pipCount(40));
    }

    @Test
    void countedLayersShareOnePipRowInTheirOwnColours() {
        List<ClientLayer> layers = List.of(
                layer("unarmed/pressure_points", 3, -1, null, LayerLook.pips(0x3F5FE0)),
                layer("axes/bark", 0, -1, null, LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44)),
                layer("taming/barbs", 2, -1, null, LayerLook.item(LayerLook.Anchor.BACK).withCount()));

        assertEquals(List.of(new LayerStyle.PipRun(0xFF3F5FE0, 3), new LayerStyle.PipRun(0xFFFFFFFF, 2)),
                LayerStyle.pipRow(layers));
    }

    @Test
    void theSharedPipRowHoldsTenPipsAtMost() {
        List<ClientLayer> layers = List.of(
                layer("a/one", 8, -1, null, LayerLook.pips(0x110000)),
                layer("a/two", 5, -1, null, LayerLook.pips(0x002200)),
                layer("a/three", 4, -1, null, LayerLook.pips(0x000033)));

        assertEquals(List.of(new LayerStyle.PipRun(0xFF110000, 8), new LayerStyle.PipRun(0xFF002200, 2)),
                LayerStyle.pipRow(layers));
    }

    @Test
    void noCountedLayerMeansNoPipRow() {
        assertEquals(List.of(), LayerStyle.pipRow(List.of(
                layer("a/zero", 0, -1, null, LayerLook.pips(0x110000)),
                layer("axes/bark", 3, -1, null, LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44)))));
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
        Id id = LayerLook.declare(Id.adapt("test/declared_mark"), LayerLook.pips(0x112233));

        assertEquals(LayerLook.Kind.PIPS, LayerLook.of(id).kind());
        assertEquals(LayerLook.NONE, LayerLook.of(Id.adapt("test/never_declared")));
    }
}
