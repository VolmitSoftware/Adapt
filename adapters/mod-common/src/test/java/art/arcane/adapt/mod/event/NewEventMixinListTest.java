package art.arcane.adapt.mod.event;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each new platform event mixin is listed, with a source, in every overlay it compiles on, and in no other. */
class NewEventMixinListTest {
    private static final List<String> OVERLAYS = List.of("main", "families/mapped", "versions/1.20.1");
    private static final List<String> ENTITY = List.of("BucketFillEvents", "CrossbowLoadEvents", "EntityTeleportEvents",
        "ItemMendEvents", "ResurrectEvents", "RiptideEvents", "ShieldDisableEvents", "WardenAngerEvents");
    private static final List<String> ENTITY_26 = List.of("PortalEvents", "SpellCastEvents");
    private static final List<String> BLOCK = List.of("BlockIgniteEvents", "BlockSpreadEvents", "FireChargeIgniteEvents",
        "LavaIgniteEvents", "LightningIgniteEvents", "LootFillEvents");
    private static final List<String> ACCESSORS = List.of("AreaEffectCloudAccess", "CreeperAccess", "FallingBlockAccess");

    @Test
    void everyOverlayListsTheSharedMixins() throws IOException {
        for (String overlay : OVERLAYS) {
            assertListed(overlay, "adapt.gap-entity.mixins.json", ENTITY);
            assertListed(overlay, "adapt.gap-block.mixins.json", BLOCK);
            assertListed(overlay, "adapt-platform.mixins.json", ACCESSORS);
        }
    }

    @Test
    void portalAndSpellMixinsLoadOnlyFrom26() throws IOException {
        assertListed("main", "adapt.gap-entity.mixins.json", ENTITY_26);
        for (String overlay : List.of("families/mapped", "versions/1.20.1")) {
            String config = read(overlay, "adapt.gap-entity.mixins.json");
            for (String mixin : ENTITY_26) {
                assertFalse(config.contains(quoted(mixin)), overlay + " " + mixin);
            }
        }
        for (String mixin : ENTITY_26) {
            assertTrue(Files.isRegularFile(source("families/mapped", "mixin/gapentity/" + mixin + ".java.removed")), mixin);
        }
    }

    @Test
    void everyListedMixinHasASource() {
        for (String mixin : concat(ENTITY, ENTITY_26)) {
            assertTrue(Files.isRegularFile(source("main", "mixin/gapentity/" + mixin + ".java")), mixin);
        }
        for (String mixin : BLOCK) {
            assertTrue(Files.isRegularFile(source("main", "mixin/gapblock/" + mixin + ".java")), mixin);
        }
        for (String accessor : ACCESSORS) {
            assertTrue(Files.isRegularFile(source("main", "platform/mixin/" + accessor + ".java")), accessor);
        }
    }

    @Test
    void versionSpecificCopiesExistWhereTheTargetDiffers() {
        assertTrue(Files.isRegularFile(source("families/mapped", "mixin/gapentity/CrossbowLoadEvents.java")));
        assertTrue(Files.isRegularFile(source("families/mapped", "mixin/gapentity/ShieldDisableEvents.java")));
        for (String mixin : List.of("CrossbowLoadEvents", "ItemMendEvents", "RiptideEvents")) {
            assertTrue(Files.isRegularFile(source("versions/1.20.1", "mixin/gapentity/" + mixin + ".java")), mixin);
        }
    }

    @Test
    void noMixinIsListedTwice() throws IOException {
        for (String overlay : OVERLAYS) {
            for (String config : List.of("adapt.gap-entity.mixins.json", "adapt.gap-block.mixins.json", "adapt-platform.mixins.json")) {
                String text = read(overlay, config);
                for (String mixin : concat(concat(ENTITY, ENTITY_26), concat(BLOCK, ACCESSORS))) {
                    int first = text.indexOf(quoted(mixin));
                    assertEquals(first, text.lastIndexOf(quoted(mixin)), overlay + " " + config + " " + mixin);
                }
            }
        }
    }

    private static void assertListed(String overlay, String config, List<String> mixins) throws IOException {
        String text = read(overlay, config);
        for (String mixin : mixins) {
            assertTrue(text.contains(quoted(mixin)), overlay + " " + config + " " + mixin);
        }
    }

    private static List<String> concat(List<String> first, List<String> second) {
        return java.util.stream.Stream.concat(first.stream(), second.stream()).toList();
    }

    private static String quoted(String mixin) {
        return "\"" + mixin + "\"";
    }

    private static String read(String overlay, String config) throws IOException {
        return Files.readString(sources().resolve(overlay).resolve("resources").resolve(config));
    }

    private static Path source(String overlay, String path) {
        return sources().resolve(overlay).resolve("java/art/arcane/adapt/mod").resolve(path);
    }

    private static Path sources() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            Path candidate = dir.resolve("adapters/mod-common/src");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            Path sibling = dir.resolve("../mod-common/src").normalize();
            if (Files.isDirectory(sibling)) {
                return sibling;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("adapters/mod-common/src not found from " + Path.of("").toAbsolutePath());
    }
}
