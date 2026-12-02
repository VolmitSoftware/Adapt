package art.arcane.adapt.client.input;

import java.util.Arrays;

/**
 * Down, press and release of a fixed set of key slots, one update per client tick. A Shift hold during which a
 * Shift-modified slot was down is a modifier hold: when it ends, slots on a Shift key report no release, so a release
 * gesture on Sneak (the Wall Jump kick) does not fire for a hold that only served as a modifier. A double-tap slot
 * reports a press only for the second of two presses at most {@link #DOUBLE_TAP_TICKS} apart, about the airtime of a
 * jump, so a jump and one more press in the air count as the server's double jump does.
 */
public final class KeyEdges {
    public static final int DOUBLE_TAP_TICKS = 12;

    private final boolean[] down;
    private final boolean[] pressed;
    private final boolean[] released;
    private final boolean[] doubleTap;
    private final int[] sinceTap;
    private boolean modifierHold;

    public KeyEdges(int slots) {
        down = new boolean[slots];
        pressed = new boolean[slots];
        released = new boolean[slots];
        doubleTap = new boolean[slots];
        sinceTap = new int[slots];
        Arrays.fill(sinceTap, -1);
    }

    /** Whether the slot fires on a double tap; changing it forgets a pending first tap. */
    public void doubleTap(int slot, boolean value) {
        if (doubleTap[slot] != value) {
            doubleTap[slot] = value;
            sinceTap[slot] = -1;
        }
    }

    /**
     * {@code active[i]}: the slot's key and modifier rule hold this tick. {@code onShift[i]}: the slot's key is a Shift
     * key. {@code needsShift[i]}: the slot is a Shift chord.
     */
    public void update(boolean[] active, boolean[] onShift, boolean[] needsShift, boolean shiftDown) {
        for (int index = 0; index < down.length; index++) {
            pressed[index] = active[index] && !down[index];
            released[index] = !active[index] && down[index];
            down[index] = active[index];
            if (needsShift[index] && active[index] && shiftDown) {
                modifierHold = true;
            }
            if (doubleTap[index]) {
                pressed[index] = secondTap(index, pressed[index]);
            }
        }
        if (modifierHold) {
            for (int index = 0; index < down.length; index++) {
                if (onShift[index]) {
                    released[index] = false;
                }
            }
        }
        if (!shiftDown) {
            modifierHold = false;
        }
    }

    private boolean secondTap(int index, boolean press) {
        if (sinceTap[index] >= 0 && ++sinceTap[index] > DOUBLE_TAP_TICKS) {
            sinceTap[index] = -1;
        }
        if (!press) {
            return false;
        }
        if (sinceTap[index] >= 0) {
            sinceTap[index] = -1;
            return true;
        }
        sinceTap[index] = 0;
        return false;
    }

    /** Takes the current state as given without edges, after a screen closes or the player appears. */
    public void rebase(boolean[] active) {
        for (int index = 0; index < down.length; index++) {
            down[index] = active[index];
            pressed[index] = false;
            released[index] = false;
            sinceTap[index] = -1;
        }
        modifierHold = false;
    }

    /**
     * While a screen is open: no presses, and every slot still down lets go once, as vanilla releases its keys when a
     * screen opens, so a hold cannot outlast a release made inside the screen. A modifier hold still swallows the
     * release of its Shift slots.
     */
    public void hold(boolean[] onShift) {
        for (int index = 0; index < down.length; index++) {
            pressed[index] = false;
            released[index] = down[index] && !(modifierHold && onShift[index]);
            down[index] = false;
            sinceTap[index] = -1;
        }
        modifierHold = false;
    }

    public int size() {
        return down.length;
    }

    public boolean down(int slot) {
        return down[slot];
    }

    public boolean pressed(int slot) {
        return pressed[slot];
    }

    public boolean released(int slot) {
        return released[slot];
    }

    /** True while the current Shift hold has served as a modifier. */
    public boolean modifierHold() {
        return modifierHold;
    }
}
