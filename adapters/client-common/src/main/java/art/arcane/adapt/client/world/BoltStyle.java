package art.arcane.adapt.client.world;

/**
 * How a bolt streak looks: it runs {@code length} blocks back from the head, blending from {@code headColor} at the
 * head to {@code tailColor} at the tail, fading from {@code peakAlpha} to nothing and thinning from {@code widthFrom}
 * to {@code widthTo} line pixels.
 */
public record BoltStyle(int tailColor, int headColor, double length, int peakAlpha, float widthFrom, float widthTo) {
    /** The red homing streak: hot at the head, deepening to blood red within 7 blocks. */
    public static final BoltStyle DEFAULT = new BoltStyle(0xC0081C, 0xFF6A4A, 7.0D, 255, 6.0F, 1.5F);

    public BoltStyle {
        if (!(length > 0.0D) || peakAlpha < 0 || peakAlpha > 255) {
            throw new IllegalArgumentException("length must be positive and peakAlpha 0 to 255");
        }
    }
}
