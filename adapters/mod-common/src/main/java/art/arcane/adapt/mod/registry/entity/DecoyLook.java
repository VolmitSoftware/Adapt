package art.arcane.adapt.mod.registry.entity;

/**
 * A decoy's synced look in one int: pose in bits 0-3, the hand in use in bits 4-5 (0 none, 1 main, 2 off), the last
 * swinging hand in bits 6-7 and a swing counter in bits 8-15, so clients see each new swing.
 */
public final class DecoyLook {
    public static final int STANDING = 0;
    public static final int CROUCHING = 1;
    public static final int FALLEN = 2;
    public static final int SCARECROW = 3;
    public static final int CLINGING = 4;

    private DecoyLook() {
    }

    public static int pose(int look) {
        return look & 0xF;
    }

    public static int useHand(int look) {
        return (look >> 4) & 0x3;
    }

    public static int swingHand(int look) {
        return (look >> 6) & 0x3;
    }

    public static int swings(int look) {
        return (look >> 8) & 0xFF;
    }

    public static int withPose(int look, int pose) {
        return (look & ~0xF) | (pose & 0xF);
    }

    public static int withUse(int look, int hand) {
        return (look & ~0x30) | ((hand & 0x3) << 4);
    }

    public static int withSwing(int look, int hand) {
        int count = (swings(look) + 1) & 0xFF;
        return (look & ~0xFFC0) | ((hand & 0x3) << 6) | (count << 8);
    }
}
