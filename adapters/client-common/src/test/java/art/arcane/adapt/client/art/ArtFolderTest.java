package art.arcane.adapt.client.art;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtFolderTest {
    @Test
    void scansValidResourcePathsOnly(@TempDir Path folder) throws IOException {
        Files.createDirectories(folder.resolve("textures/particle"));
        Files.writeString(folder.resolve("textures/particle/spark_0.png"), "x");
        Files.writeString(folder.resolve("textures/particle/Upper.png"), "x");
        Files.writeString(folder.resolve(".DS_Store"), "x");
        Map<String, Path> files = ArtFolder.scan(folder);
        assertEquals(1, files.size());
        assertTrue(files.containsKey("textures/particle/spark_0.png"));
    }

    @Test
    void missingFolderIsEmpty(@TempDir Path folder) {
        assertTrue(ArtFolder.scan(folder.resolve("absent")).isEmpty());
    }

    @Test
    void rejectsPathsMinecraftCannotName() {
        assertFalse(ArtFolder.valid("../escape.png"));
        assertFalse(ArtFolder.valid("Textures/x.png"));
        assertTrue(ArtFolder.valid("adapt_fx/cues/stealth/void_step.json"));
    }
}
