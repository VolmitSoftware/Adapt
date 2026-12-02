package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModPlatformHost;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Server rules for tick scaling, read from {@code time.properties} in Adapt's config folder and written with defaults. */
public final class TimeSettings {
    public static final String FILE = "time.properties";
    public static final String MAX_FACTOR = "max-factor";

    private TimeSettings() {
    }

    /** The highest factor any block or entity runs at, from 1 to {@link ModTimePort#MAX_FACTOR}. */
    public static double maxFactor() {
        ModPlatformHost host = ModPlatform.host();
        return host == null ? ModTimePort.MAX_FACTOR : maxFactor(host.dataDirectory().resolve(FILE));
    }

    static double maxFactor(Path file) {
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException failure) {
                return ModTimePort.MAX_FACTOR;
            }
        } else {
            properties.setProperty(MAX_FACTOR, Double.toString(ModTimePort.MAX_FACTOR));
            try {
                Files.createDirectories(file.getParent());
                try (OutputStream out = Files.newOutputStream(file)) {
                    properties.store(out, "Adapt tick scaling");
                }
            } catch (IOException ignored) {
                return ModTimePort.MAX_FACTOR;
            }
        }
        return parse(properties);
    }

    static double parse(Properties properties) {
        double cap;
        try {
            cap = Double.parseDouble(properties.getProperty(MAX_FACTOR, Double.toString(ModTimePort.MAX_FACTOR)).trim());
        } catch (NumberFormatException invalid) {
            return ModTimePort.MAX_FACTOR;
        }
        return Double.isFinite(cap) ? Math.max(1.0D, Math.min(ModTimePort.MAX_FACTOR, cap)) : ModTimePort.MAX_FACTOR;
    }
}
