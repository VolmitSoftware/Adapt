package art.arcane.adapt.pack.bake;

import art.arcane.adapt.engine.asset.AdaptAssetCatalog;
import art.arcane.adapt.engine.asset.AssetCatalog;
import art.arcane.adapt.engine.asset.SkillLook;
import art.arcane.adapt.engine.asset.SkillLooks;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.LookModel;
import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.pack.runtime.CatalogSnapshot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pack draws every item look the way the client mod does on 26.x, addon looks included, the same every bake. */
class ItemLookBakeTest {
    private static final AssetCatalog TWO_KITS = TestCatalogs.builtin(List.of(), Set.of("herbalism", "hunter"));

    @Test
    void thePackCarriesEveryBuiltInLook() throws IOException {
        PackBake.Result first = PackBake.build(BakeRequest.of(TWO_KITS));
        Map<String, byte[]> files = unzip(first.zip());
        for (ItemLook look : ItemLooks.LOOKS) {
            assertTrue(files.containsKey(look.texturePath()), "texture of " + look.id());
            assertTrue(files.containsKey(look.modelPath()), "model of " + look.id());
            String definition = "assets/minecraft/items/" + look.material().path() + ".json";
            assertTrue(files.containsKey(definition), "definition of " + look.material());
            assertTrue(new String(files.get(definition), StandardCharsets.UTF_8).contains("\"threshold\": " + look.number()), look.id().toString());
        }
        assertEquals(first.sha1(), PackBake.build(BakeRequest.of(TWO_KITS)).sha1());
    }

    @Test
    void anAddonLookShipsInThePack() throws IOException {
        AdaptAssetCatalog catalog = TestCatalogs.builtin(List.of(), Set.of("herbalism"));
        Map<String, byte[]> addon = new LinkedHashMap<>();
        addon.put("looks/lantern.json", "{\"material\": \"minecraft:stick\", \"model\": \"handheld\"}".getBytes(StandardCharsets.UTF_8));
        addon.put("textures/item/lantern.png", square());
        catalog.install(TestCatalogs.memory("example", addon), "example");
        ItemLook lantern = new ItemLook(Id.of("example", "lantern"), Id.minecraft("stick"), LookModel.HANDHELD,
                ItemLooks.addonNumber(Id.of("example", "lantern")));
        assertEquals(List.of(lantern), catalog.itemLooks());

        Map<String, byte[]> files = unzip(PackBake.build(BakeRequest.of(CatalogSnapshot.of(catalog))).zip());
        assertTrue(files.containsKey("assets/example/textures/item/lantern.png"));
        assertTrue(files.containsKey("assets/example/models/item/lantern.json"));
        String stick = new String(files.get("assets/minecraft/items/stick.json"), StandardCharsets.UTF_8);
        assertTrue(stick.contains("\"threshold\": " + lantern.number()), stick);
        assertTrue(stick.contains("\"model\": \"example:item/lantern\""), stick);
        assertTrue(stick.contains("\"threshold\": " + ItemLooks.number("chalk-arc-bow")), stick);
        assertTrue(new String(files.get("assets/example/models/item/lantern.json"), StandardCharsets.UTF_8).contains("minecraft:item/handheld"));
    }

    @Test
    void anAddonLookWithoutItsTextureIsLeftOut() {
        List<String> problems = new ArrayList<>();
        AdaptAssetCatalog catalog = new AdaptAssetCatalog(new SkillLooks() {
            @Override
            public List<Id> ids() {
                return List.of();
            }

            @Override
            public Optional<SkillLook> look(Id skill) {
                return Optional.empty();
            }
        }, problems::add);
        Map<String, byte[]> addon = new LinkedHashMap<>();
        addon.put("looks/lantern.json", "{\"material\": \"minecraft:stick\"}".getBytes(StandardCharsets.UTF_8));
        addon.put("looks/broken.json", "{\"model\": \"handheld\"}".getBytes(StandardCharsets.UTF_8));
        catalog.install(TestCatalogs.memory("example", addon), "example");
        assertEquals(List.of(), catalog.itemLooks());
        assertEquals(2, problems.size(), problems.toString());
        assertTrue(String.join("\n", problems).contains("lantern.png"), problems.toString());
        assertTrue(String.join("\n", problems).contains("material"), problems.toString());
    }

    private static byte[] square() {
        Raster raster = new Raster(16, 16);
        for (int y = 2; y < 14; y++) {
            for (int x = 2; x < 14; x++) {
                raster.set(x, y, 0xFF8A5A2B);
            }
        }
        return raster.png();
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                files.put(entry.getName(), in.readAllBytes());
            }
        }
        return files;
    }
}
