package art.arcane.adapt.client.items.look;

import art.arcane.adapt.client.assets.ReceivedAssets;
import art.arcane.adapt.client.protocol.AssetRef;
import art.arcane.adapt.engine.asset.AssetHashes;
import art.arcane.adapt.engine.asset.PngImages;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemLookPackTest {
    private static final String LOOK = "example:looks/wand.json";
    private static final String TEXTURE = "example:textures/item/wand.png";
    private static final byte[] LOOK_JSON = "{\"material\": \"minecraft:stick\", \"model\": \"handheld\"}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ICON = PngImages.encode(16, 16, new int[16 * 16]);
    private static final byte[] LARGE = PngImages.encode(32, 32, new int[32 * 32]);
    private static final String WAND = "example:item/wand";

    @Test
    void receivedLooksDrawOnTheirMaterialBesideTheBuiltInOnes() {
        Map<String, byte[]> files = ItemLookPack.build(ItemLookFiles.Family.MODERN, Map.of(LOOK, LOOK_JSON, TEXTURE, ICON));

        assertArrayEquals(ICON, files.get("assets/example/textures/item/wand.png"));
        assertTrue(text(files, "assets/example/models/item/wand.json").contains("minecraft:item/handheld"));
        String stick = text(files, "assets/minecraft/items/stick.json");
        assertTrue(stick.contains(WAND));
        assertTrue(stick.contains("\"threshold\": " + ItemLooks.addonNumber(Id.of("example", "wand"))));
        assertTrue(stick.contains("adapt:item/chalk-arc-bow"));
        assertTrue(files.containsKey("assets/adapt/models/item/knowledge-orb.json"));
    }

    @Test
    void legacyClientsGetItemModelOverrides() {
        Map<String, byte[]> files = ItemLookPack.build(ItemLookFiles.Family.LEGACY, Map.of(LOOK, LOOK_JSON, TEXTURE, ICON));

        assertTrue(text(files, "assets/minecraft/models/item/stick.json").contains(WAND));
        assertFalse(files.containsKey("assets/minecraft/items/stick.json"));
    }

    @Test
    void looksTheServerWouldRejectAreLeftOut() {
        assertEquals(Map.of(), ItemLookPack.build(ItemLookFiles.Family.MODERN, Map.of()));
        assertEquals(Map.of(), ItemLookPack.build(ItemLookFiles.Family.MODERN, Map.of(LOOK, LOOK_JSON)));
        assertEquals(Map.of(), ItemLookPack.build(ItemLookFiles.Family.MODERN, Map.of(LOOK, LOOK_JSON, TEXTURE, LARGE)));
        assertEquals(Map.of(), ItemLookPack.build(ItemLookFiles.Family.MODERN,
                Map.of(LOOK, "{}".getBytes(StandardCharsets.UTF_8), TEXTURE, ICON)));
        assertEquals(Map.of(), ItemLookPack.build(ItemLookFiles.Family.MODERN,
                Map.of("adapt:looks/wand.json", LOOK_JSON, "adapt:textures/item/wand.png", ICON)));
    }

    @Test
    void theClientReloadsOnceWhenLooksSettleAndOnceWhenTheyAreDropped() {
        List<String> reloads = new ArrayList<>();
        ItemLookPack pack = new ItemLookPack(ItemLookFiles.Family.MODERN, () -> reloads.add("reload"));
        ReceivedAssets assets = new ReceivedAssets();

        pack.tick(assets);
        assertEquals(List.of(), reloads);

        assets.manifest(List.of(new AssetRef(LOOK, AssetHashes.sha1(LOOK_JSON)), new AssetRef(TEXTURE, AssetHashes.sha1(ICON))));
        assets.asset(LOOK, AssetHashes.sha1(LOOK_JSON), LOOK_JSON);
        pack.tick(assets);
        assertEquals(List.of(), reloads);
        assertNull(pack.file("example", "textures/item/wand.png"));

        assets.asset(TEXTURE, AssetHashes.sha1(ICON), ICON);
        pack.tick(assets);
        pack.tick(assets);
        assertEquals(List.of("reload"), reloads);
        assertArrayEquals(ICON, pack.file("example", "textures/item/wand.png"));
        assertEquals(Set.of("textures/item/wand.png"), pack.list("example", "textures").keySet());
        assertTrue(pack.namespaces().containsAll(Set.of("adapt", "example", "minecraft")));

        assets.reset();
        pack.tick(assets);
        assertEquals(List.of("reload", "reload"), reloads);
        assertNull(pack.file("example", "textures/item/wand.png"));
        assertEquals(Set.of(), pack.namespaces());
    }

    private static String text(Map<String, byte[]> files, String path) {
        byte[] bytes = files.get(path);
        return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
    }
}
