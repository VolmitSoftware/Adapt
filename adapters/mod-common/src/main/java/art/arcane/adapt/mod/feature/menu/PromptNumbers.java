package art.arcane.adapt.mod.feature.menu;

/** Text forms of prompt values: numbers shown as text, and option ids. */
final class PromptNumbers {
    private PromptNumbers() {
    }

    static String format(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1.0E15 ? Long.toString((long) value) : Double.toString(value);
    }

    /** The option index an option id names, or -1. */
    static int index(String id, int options) {
        try {
            int index = Integer.parseInt(id.trim());
            return index >= 0 && index < options ? index : -1;
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }
}
