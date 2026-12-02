package art.arcane.adapt.mod.fidelity.hold;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoldSettingsTest {
    @Test
    void playersAreHoldableUntilSwitchedOff(@TempDir Path folder) throws Exception {
        Path file = folder.resolve(HoldSettings.FILE);
        HoldSettings first = HoldSettings.load(file);
        assertTrue(first.playersHoldable());
        assertTrue(Files.isRegularFile(file));
        Files.writeString(file, HoldSettings.PLAYERS_HOLDABLE + "=false\n" + HoldSettings.MASS_CAP + "=300\n");
        HoldSettings changed = HoldSettings.load(file);
        assertFalse(changed.playersHoldable());
        assertEquals(300.0D, changed.massCap(), 1.0E-9D);
    }

    @Test
    void badCapFallsBackToDefault() {
        Properties properties = new Properties();
        properties.setProperty(HoldSettings.MASS_CAP, "-5");
        assertEquals(HoldSettings.DEFAULT_MASS_CAP, HoldSettings.parse(properties).massCap(), 1.0E-9D);
        properties.setProperty(HoldSettings.MASS_CAP, "heavy");
        assertEquals(HoldSettings.DEFAULT_MASS_CAP, HoldSettings.parse(properties).massCap(), 1.0E-9D);
    }
}
