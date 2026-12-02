package art.arcane.adapt.client;

import art.arcane.adapt.api.input.KeyModifier;

/** Which of the bindings sharing a key fires, by the modifiers held, on loaders without key modifiers. */
public final class ShiftChord {
    public static final String LABEL = "key.adapt.shift_chord";

    private ShiftChord() {
    }

    /**
     * Whether a binding whose key is down is the one that fires. A binding with a modifier needs that modifier held; a
     * plain binding yields while another binding on the same key has its modifier held, so exactly one of a plain
     * binding and its Shift twin fires.
     */
    public static boolean selects(KeyModifier own, boolean shift, boolean control, boolean alt, boolean twinHeld) {
        return switch (own) {
            case NONE -> !twinHeld;
            case SHIFT -> shift;
            case CONTROL -> control;
            case ALT -> alt;
        };
    }

    public static boolean held(KeyModifier modifier, boolean shift, boolean control, boolean alt) {
        return switch (modifier) {
            case NONE -> false;
            case SHIFT -> shift;
            case CONTROL -> control;
            case ALT -> alt;
        };
    }
}
