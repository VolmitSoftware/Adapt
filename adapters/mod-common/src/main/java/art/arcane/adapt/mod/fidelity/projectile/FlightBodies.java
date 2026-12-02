package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** Spawns thrown, bolt and hook bodies. Each port stays unavailable until its entity installs a factory. */
public final class FlightBodies {
    /**
     * Thrown item and thrown block entities. {@code keeps} is the real item the body stands for: it drops when the body
     * lands without being placed, and the saved entity drops it when it is loaded back after its flight ended.
     */
    public interface ThrownFactory {
        Optional<FlightBody> item(ItemRef item, Loc at, Id style, @Nullable ItemRef keeps);

        Optional<FlightBody> blocks(List<BlockStateRef> blocks, List<Vec3> offsets, Loc at, Id style,
                                    @Nullable ItemRef keeps);
    }

    /** Bolt entities. */
    @FunctionalInterface
    public interface BoltFactory {
        Optional<FlightBody> bolt(Loc at, Id style, @Nullable Id trail);
    }

    /** Hook entities. */
    @FunctionalInterface
    public interface HookFactory {
        Optional<FlightBody> hook(Loc at, Id style);
    }

    private static volatile ThrownFactory thrown;
    private static volatile HookFactory hooks;
    private static volatile BoltFactory bolts;

    private FlightBodies() {
    }

    public static void install(ThrownFactory value) {
        thrown = value;
    }

    public static void install(BoltFactory value) {
        bolts = value;
    }

    public static void install(HookFactory value) {
        hooks = value;
    }

    public static boolean thrownReady() {
        return thrown != null;
    }

    public static boolean boltsReady() {
        return bolts != null;
    }

    /** A hook body for a rope ability to fly with {@link HookFlight}; empty until the hook entity is installed. */
    public static Optional<FlightBody> hook(Loc at, Id style) {
        HookFactory current = hooks;
        return current == null ? Optional.empty() : current.hook(at, style);
    }

    static Optional<FlightBody> item(ItemRef item, Loc at, Id style, @Nullable ItemRef keeps) {
        ThrownFactory current = thrown;
        return current == null ? Optional.empty() : current.item(item, at, style, keeps);
    }

    static Optional<FlightBody> blocks(List<BlockStateRef> blocks, List<Vec3> offsets, Loc at, Id style,
                                       @Nullable ItemRef keeps) {
        ThrownFactory current = thrown;
        return current == null ? Optional.empty() : current.blocks(blocks, offsets, at, style, keeps);
    }

    static Optional<FlightBody> bolt(Loc at, Id style, @Nullable Id trail) {
        BoltFactory current = bolts;
        return current == null ? Optional.empty() : current.bolt(at, style, trail);
    }
}
