package art.arcane.adapt.mod.registry.entity;

/**
 * The synced dress of a decoy: the block it is coated in and the items it shows in its main and off hand in place of
 * its owner's, each an id or empty, joined by {@code ;}.
 */
public record DecoyDress(String coat, String mainHand, String offHand) {
    public static final DecoyDress NONE = new DecoyDress("", "", "");

    public DecoyDress {
        coat = clean(coat);
        mainHand = clean(mainHand);
        offHand = clean(offHand);
    }

    public static DecoyDress decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return NONE;
        }
        String[] parts = encoded.split(";", -1);
        return new DecoyDress(part(parts, 0), part(parts, 1), part(parts, 2));
    }

    public String encode() {
        return isEmpty() ? "" : coat + ";" + mainHand + ";" + offHand;
    }

    public boolean isEmpty() {
        return coat.isEmpty() && mainHand.isEmpty() && offHand.isEmpty();
    }

    public DecoyDress withCoat(String block) {
        return new DecoyDress(block, mainHand, offHand);
    }

    /** {@code hand} is 1 for the main hand and 2 for the off hand. */
    public DecoyDress withHeld(int hand, String item) {
        return hand == 2 ? new DecoyDress(coat, mainHand, item) : new DecoyDress(coat, item, offHand);
    }

    private static String part(String[] parts, int index) {
        return index < parts.length ? parts[index] : "";
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace(";", "");
    }
}
