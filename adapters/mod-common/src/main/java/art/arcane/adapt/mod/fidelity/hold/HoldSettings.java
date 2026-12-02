package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModPlatformHost;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Server rules for holds, read from {@code holds.properties} in Adapt's config folder and written with defaults. */
public final class HoldSettings {
    public static final String FILE = "holds.properties";
    public static final String PLAYERS_HOLDABLE = "players-holdable";
    public static final String MASS_CAP = "mass-cap";
    public static final double DEFAULT_MASS_CAP = 1000.0D;

    private final boolean playersHoldable;
    private final double massCap;

    public HoldSettings(boolean playersHoldable, double massCap) {
        this.playersHoldable = playersHoldable;
        this.massCap = massCap;
    }

    public static HoldSettings defaults() {
        return new HoldSettings(true, DEFAULT_MASS_CAP);
    }

    /** Reads the file, writing it with defaults when it is missing; defaults when the platform is not running. */
    public static HoldSettings load() {
        ModPlatformHost host = ModPlatform.host();
        if (host == null) {
            return defaults();
        }
        return load(host.dataDirectory().resolve(FILE));
    }

    static HoldSettings load(Path file) {
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException failure) {
                return defaults();
            }
        } else {
            properties.setProperty(PLAYERS_HOLDABLE, "true");
            properties.setProperty(MASS_CAP, Double.toString(DEFAULT_MASS_CAP));
            try {
                Files.createDirectories(file.getParent());
                try (OutputStream out = Files.newOutputStream(file)) {
                    properties.store(out, "Adapt holds");
                }
            } catch (IOException ignored) {
                return defaults();
            }
        }
        return parse(properties);
    }

    static HoldSettings parse(Properties properties) {
        boolean players = !"false".equalsIgnoreCase(properties.getProperty(PLAYERS_HOLDABLE, "true").trim());
        double cap;
        try {
            cap = Double.parseDouble(properties.getProperty(MASS_CAP, Double.toString(DEFAULT_MASS_CAP)).trim());
        } catch (NumberFormatException invalid) {
            cap = DEFAULT_MASS_CAP;
        }
        return new HoldSettings(players, Double.isFinite(cap) && cap > 0.0D ? cap : DEFAULT_MASS_CAP);
    }

    public boolean playersHoldable() {
        return playersHoldable;
    }

    public double massCap() {
        return massCap;
    }
}
