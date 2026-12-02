package art.arcane.adapt.client.gravity;

import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The eight gravity bindings with their Shift modifier. The key layer hands every gravity press here instead of
 * sending a {@code KeyAct}; the server decides and turns, and the frame arrives through the Optics sync.
 */
public final class GravityClient {
    private static final Set<String> PATHS = Set.of("architect/gravity_flip", "architect/gravity_home",
        "architect/gravity_step_back", "architect/gravity_face_pick", "architect/gravity_ahead", "architect/gravity_behind",
        "architect/gravity_left", "architect/gravity_right");
    private static volatile Consumer<MotionFrame.ToServer> sender = (MotionFrame.ToServer frame) -> {
    };
    private static volatile boolean modifierHold;

    private GravityClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        modifierHold = false;
    }

    /** Where gravity acts go: the client side of the {@code adapt:motion} channel. */
    public static void connect(Consumer<MotionFrame.ToServer> frames) {
        sender = Objects.requireNonNull(frames, "frames");
    }

    /** Whether {@code binding} is one of the eight gravity bindings this class takes. */
    public static boolean handles(Id binding) {
        return Id.ADAPT.equals(binding.namespace()) && PATHS.contains(binding.path());
    }

    /**
     * A press of a gravity binding, already chosen by the physical Shift rule; {@code withShift} when the mapping that
     * fired is the one with the Shift modifier, which marks the hold as a modifier hold. Does nothing while riding or
     * sleeping; the key layer sends nothing while a screen is open.
     */
    public static void press(Id binding, boolean withShift) {
        if (!record(binding, withShift)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player == null || player.isPassenger() || player.isSleeping()) {
            return;
        }
        sender.accept(new MotionFrame.GravityAct(binding, facing(player.getYRot())));
    }

    /**
     * Called when Sneak is released. True when that hold carried a gravity Shift press, so abilities that fire on
     * Sneak release, such as the Wall Jump kick, must skip it. Clears the mark.
     */
    public static boolean sneakReleased() {
        boolean held = modifierHold;
        modifierHold = false;
        return held;
    }

    /** Whether the current Sneak hold has carried a gravity Shift press. */
    public static boolean modifierHold() {
        return modifierHold;
    }

    static boolean record(Id binding, boolean withShift) {
        if (!handles(binding)) {
            return false;
        }
        if (withShift) {
            modifierHold = true;
        }
        return true;
    }

    /** Local yaw snapped to a horizontal direction of the frame: 0 south, 1 west, 2 north, 3 east. */
    static int facing(float yaw) {
        return Math.floorMod(Math.round(yaw / 90.0F), 4);
    }
}
