package art.arcane.adapt.mod.fidelity.mob;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccentSettingsTest {
    @Test
    void missingFileIsWrittenEnabled(@TempDir Path folder) {
        Path file = folder.resolve(AccentSettings.FILE);
        assertTrue(AccentSettings.enabled(file));
        assertTrue(Files.isRegularFile(file));
    }

    @Test
    void falseTurnsAccentsOff(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(AccentSettings.FILE);
        Files.writeString(file, "enabled = False\n");
        assertFalse(AccentSettings.enabled(file));
    }

    @Test
    void anythingElseKeepsThemOn() {
        Properties properties = new Properties();
        properties.setProperty(AccentSettings.ENABLED, "maybe");
        assertTrue(AccentSettings.parse(properties));
    }
}
