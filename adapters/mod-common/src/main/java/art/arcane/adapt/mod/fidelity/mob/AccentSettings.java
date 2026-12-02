package art.arcane.adapt.mod.fidelity.mob;

import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModPlatformHost;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Whether mob accents play, from {@code accents.properties} in Adapt's config folder, written with defaults. */
public final class AccentSettings {
    public static final String FILE = "accents.properties";
    public static final String ENABLED = "enabled";

    private AccentSettings() {
    }

    /** True unless the server owner turned accents off; true when the platform is not running. */
    public static boolean enabled() {
        ModPlatformHost host = ModPlatform.host();
        return host == null || enabled(host.dataDirectory().resolve(FILE));
    }

    static boolean enabled(Path file) {
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException failure) {
                return true;
            }
        } else {
            properties.setProperty(ENABLED, "true");
            try {
                Files.createDirectories(file.getParent());
                try (OutputStream out = Files.newOutputStream(file)) {
                    properties.store(out, "Adapt mob accents");
                }
            } catch (IOException ignored) {
                return true;
            }
        }
        return parse(properties);
    }

    static boolean parse(Properties properties) {
        return !"false".equalsIgnoreCase(properties.getProperty(ENABLED, "true").trim());
    }
}
