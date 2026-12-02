package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.platform.value.Loc;

import java.util.Optional;

/** Spawns hold anchors. Holds stay unavailable until the hold anchor entity installs its factory. */
public final class HoldBodies {
    /** Creates one anchor at a location. */
    @FunctionalInterface
    public interface Factory {
        Optional<HoldBody> spawn(Loc at);
    }

    private static volatile Factory factory;

    private HoldBodies() {
    }

    public static void install(Factory value) {
        factory = value;
    }

    public static boolean ready() {
        return factory != null;
    }

    static Optional<HoldBody> spawn(Loc at) {
        Factory current = factory;
        return current == null ? Optional.empty() : current.spawn(at);
    }
}
