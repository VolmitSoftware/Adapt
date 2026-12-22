package art.arcane.adapt.mod.mixin;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The first-person skin arm hook loads on every target whose player renderer is AvatarRenderer, and on no other. */
class SkinArmMixinListTest {
    private static final String ENTRY = "\"fidelity.client.SkinArmEvents\"";
    private static final Path SOURCES = Path.of("..", "mod-common", "src");

    @Test
    void everyAvatarRendererTargetListsTheHook() throws IOException {
        for (String config : List.of("main", "versions/26.1.2", "versions/26.2")) {
            assertTrue(read(config).contains(ENTRY), config);
        }
    }

    @Test
    void theMappedTargetsNeitherListNorCompileIt() throws IOException {
        assertFalse(read("families/mapped").contains(ENTRY));
        assertTrue(Files.isRegularFile(SOURCES.resolve(
                "families/mapped/java/art/arcane/adapt/mod/mixin/fidelity/client/SkinArmEvents.java.removed")));
    }

    private static String read(String overlay) throws IOException {
        return Files.readString(SOURCES.resolve(overlay).resolve("resources/adapt.mixins.json"));
    }
}
