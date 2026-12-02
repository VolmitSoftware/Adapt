package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;

/**
 * The input of one kernel tick packed into {@code MotionAct.flags}, and the input the server replays from it. Bits 0
 * to 23 hold down, pressed and released per vanilla action, 24 to 26 the kernel's own bindings, 27 to 30 the signs of
 * forward and strafe, and 31 marks a binding on a key of its own.
 */
public final class MotionBits {
    private static final int ACTIONS = 8;
    private static final int PRESSED = 8;
    private static final int RELEASED = 16;
    private static final int BINDING_DOWN = 1 << 24;
    private static final int BINDING_PRESSED = 1 << 25;
    private static final int BINDING_RELEASED = 1 << 26;
    private static final int FORWARD_PLUS = 1 << 27;
    private static final int FORWARD_MINUS = 1 << 28;
    private static final int STRAFE_PLUS = 1 << 29;
    private static final int STRAFE_MINUS = 1 << 30;
    private static final int BINDING_OWN_KEY = 1 << 31;

    private MotionBits() {
    }

    /** Packs {@code input}; {@code bindings} are the binding ids the kernel asked about this tick. */
    public static int pack(MotionInput input, Iterable<Id> bindings) {
        int bits = 0;
        for (VanillaAction action : VanillaAction.values()) {
            int index = action.ordinal();
            if (index >= ACTIONS) {
                continue;
            }
            bits |= input.down(action) ? 1 << index : 0;
            bits |= input.pressed(action) ? 1 << (PRESSED + index) : 0;
            bits |= input.released(action) ? 1 << (RELEASED + index) : 0;
        }
        for (Id binding : bindings) {
            bits |= input.down(binding) ? BINDING_DOWN : 0;
            bits |= input.pressed(binding) ? BINDING_PRESSED : 0;
            bits |= input.released(binding) ? BINDING_RELEASED : 0;
            bits |= input.following(binding) ? 0 : BINDING_OWN_KEY;
        }
        bits |= input.forward() > 0.0F ? FORWARD_PLUS : input.forward() < 0.0F ? FORWARD_MINUS : 0;
        bits |= input.strafe() > 0.0F ? STRAFE_PLUS : input.strafe() < 0.0F ? STRAFE_MINUS : 0;
        return bits;
    }

    /** The input the server runs a kernel with: every binding answers with the packed binding bits. */
    public static MotionInput replay(int bits, Vec3 look, long tick) {
        return new Replay(bits, Objects.requireNonNull(look, "look"), tick);
    }

    private record Replay(int bits, Vec3 look, long tick) implements MotionInput {
        @Override
        public boolean down(VanillaAction action) {
            return action.ordinal() < ACTIONS && (bits & 1 << action.ordinal()) != 0;
        }

        @Override
        public boolean pressed(VanillaAction action) {
            return action.ordinal() < ACTIONS && (bits & 1 << (PRESSED + action.ordinal())) != 0;
        }

        @Override
        public boolean released(VanillaAction action) {
            return action.ordinal() < ACTIONS && (bits & 1 << (RELEASED + action.ordinal())) != 0;
        }

        @Override
        public boolean down(Id binding) {
            return (bits & BINDING_DOWN) != 0;
        }

        @Override
        public boolean pressed(Id binding) {
            return (bits & BINDING_PRESSED) != 0;
        }

        @Override
        public boolean released(Id binding) {
            return (bits & BINDING_RELEASED) != 0;
        }

        @Override
        public boolean following(Id binding) {
            return (bits & BINDING_OWN_KEY) == 0;
        }

        @Override
        public float forward() {
            return (bits & FORWARD_PLUS) != 0 ? 1.0F : (bits & FORWARD_MINUS) != 0 ? -1.0F : 0.0F;
        }

        @Override
        public float strafe() {
            return (bits & STRAFE_PLUS) != 0 ? 1.0F : (bits & STRAFE_MINUS) != 0 ? -1.0F : 0.0F;
        }
    }
}
