package art.arcane.adapt.pack.bake;

import art.arcane.adapt.engine.asset.AdaptAssetCatalog;
import art.arcane.adapt.engine.asset.AssetCatalog;
import art.arcane.adapt.engine.asset.SkillLook;
import art.arcane.adapt.engine.asset.SkillLooks;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.engine.item.look.LookModel;
import art.arcane.adapt.engine.item.look.VanillaItems;
import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.pack.runtime.CatalogSnapshot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLookLedger;
import art.arcane.adapt.util.common.misc.ItemLooks;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

/**
 * The pack draws every item look the way the client mod does on 26.x, addon looks included, the same every bake; every
 * look the ledger lists, retired ones included, keeps its number on its material; and a client on any supported release
 * falls back to that release's own vanilla art.
 */
class ItemLookBakeTest {
    private static final AssetCatalog TWO_KITS = TestCatalogs.builtin(List.of(), Set.of("herbalism", "hunter"));

    @Test
    void thePackCarriesEveryBuiltInLook() throws IOException {
        PackBake.Result first = PackBake.build(BakeRequest.of(TWO_KITS));
        Map<String, byte[]> files = unzip(first.zip());
        for (ItemLook look : ItemLooks.drawn()) {
            assertTrue(files.containsKey(look.texturePath()), "texture of " + look.id());
            assertTrue(files.containsKey(look.modelPath()), "model of " + look.id());
            String definition = "assets/minecraft/items/" + look.material().path() + ".json";
            assertTrue(files.containsKey(definition), "definition of " + look.material());
            assertTrue(new String(files.get(definition), StandardCharsets.UTF_8).contains("\"threshold\":" + look.number()), look.id().toString());
        }
        assertEquals(first.sha1(), PackBake.build(BakeRequest.of(TWO_KITS)).sha1());
    }

    @Test
    void everyLedgerRowKeepsItsNumberOnItsMaterial() throws IOException {
        Map<String, byte[]> files = unzip(PackBake.build(BakeRequest.of(TWO_KITS)).zip());
        List<String> overlays = new ArrayList<>();
        for (JsonElement entry : JsonParser.parseString(new String(files.get("pack.mcmeta"), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("overlays").getAsJsonArray("entries")) {
            overlays.add(entry.getAsJsonObject().get("directory").getAsString());
        }
        List<String> wrong = new ArrayList<>();
        for (ItemLook row : ItemLookLedger.rows()) {
            String definition = "assets/minecraft/items/" + row.material().path() + ".json";
            List<String> copies = new ArrayList<>(List.of(definition));
            for (String overlay : overlays) {
                if (files.containsKey(overlay + "/" + definition)) {
                    copies.add(overlay + "/" + definition);
                }
            }
            for (String copy : copies) {
                if (!files.containsKey(copy) || !draws(json(files.get(copy)), row.number(), row.art().toString())) {
                    wrong.add(row.number() + " " + row.id() + " in " + copy);
                }
            }
            if (!files.containsKey(row.modelPath()) || !files.containsKey(row.texturePath())) {
                wrong.add(row.id() + " model or texture");
            }
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyReleaseFallsBackToItsOwnVanillaArt() throws IOException {
        Map<String, byte[]> files = unzip(PackBake.build(BakeRequest.of(TWO_KITS)).zip());
        JsonObject meta = json(files.get("pack.mcmeta"));
        VanillaItems vanilla = VanillaItems.builtin();
        List<String> wrong = new ArrayList<>();
        for (VanillaItems.Release release : vanilla.releases(ItemLookFiles.Family.MODERN)) {
            assertTrue(release.format() >= PackWriter.MIN_FORMAT && release.format() <= PackWriter.MAX_FORMAT, release.toString());
            for (ItemLook look : ItemLooks.drawn()) {
                JsonObject expected = vanilla.definition(look.material().path(), release);
                if (expected == null) {
                    continue;
                }
                String path = resolve(files, meta, "assets/minecraft/items/" + look.material().path() + ".json", release.format());
                JsonObject resolved = json(files.get(path));
                JsonObject dispatch = resolved.getAsJsonObject("model");
                List<JsonElement> fallbacks = new ArrayList<>(List.of(dispatch.get("fallback")));
                for (JsonElement entry : dispatch.getAsJsonArray("entries")) {
                    JsonObject model = entry.getAsJsonObject().getAsJsonObject("model");
                    if (!model.has("model") || !model.get("model").isJsonPrimitive() || model.get("model").getAsString().startsWith("minecraft:")) {
                        fallbacks.add(model);
                    }
                }
                for (JsonElement fallback : fallbacks) {
                    if (!fallback.equals(expected.get("model"))) {
                        wrong.add(look.material() + " on " + release.version() + " from " + path);
                    }
                }
                for (String key : expected.keySet()) {
                    if (!"model".equals(key) && !expected.get(key).equals(resolved.get(key))) {
                        wrong.add(look.material() + " " + key + " on " + release.version() + " from " + path);
                    }
                }
            }
        }
        assertEquals(List.of(), wrong.stream().distinct().toList());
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
        assertTrue(stick.contains("\"threshold\":" + lantern.number()), stick);
        assertTrue(stick.contains("\"model\":\"example:item/lantern\""), stick);
        assertTrue(stick.contains("\"threshold\":" + ItemLooks.number("chalk-arc-bow")), stick);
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

    /** Whether a generated definition draws {@code art} from threshold {@code number}. */
    private static boolean draws(JsonObject definition, int number, String art) {
        for (JsonElement element : definition.getAsJsonObject("model").getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            if (entry.get("threshold").getAsInt() == number) {
                return art.equals(entry.getAsJsonObject("model").get("model").getAsString());
            }
        }
        return false;
    }

    /**
     * The file a client on pack format {@code format} reads at {@code path}: the last overlay {@code meta} lists whose
     * range holds the format and which has the file, else the base pack's.
     */
    private static String resolve(Map<String, byte[]> files, JsonObject meta, String path, int format) {
        String found = path;
        for (JsonElement element : meta.getAsJsonObject("overlays").getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            String inOverlay = entry.get("directory").getAsString() + "/" + path;
            if (entry.get("min_format").getAsInt() <= format && format <= entry.get("max_format").getAsInt() && files.containsKey(inOverlay)) {
                found = inOverlay;
            }
        }
        return found;
    }

    private static JsonObject json(byte[] bytes) {
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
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
