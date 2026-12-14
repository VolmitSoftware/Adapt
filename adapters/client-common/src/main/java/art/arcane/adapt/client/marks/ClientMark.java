package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;

/** One mark as the client holds it: the frame that drew it and the wall-clock millisecond it ends. */
public record ClientMark(FxFrame.Mark frame, long expiresAt) {
    public FxFrame.Mark.Kind kind() {
        return frame.kind();
    }

    /** Packed ARGB from the frame's RGB and opacity. */
    public int argb() {
        int alpha = Math.round(Math.max(0.0F, Math.min(1.0F, frame.alpha())) * 255.0F);
        int rgb = frame.color() == FxFrame.NO_COLOR ? 0xFFFFFF : frame.color() & 0xFFFFFF;
        return (alpha << 24) | rgb;
    }

    /** The box a BOX, AREA or GHOST mark covers as {minX, minY, minZ, maxX, maxY, maxZ}; a LINE's endpoints otherwise. */
    public double[] bounds() {
        return switch (frame.kind()) {
            case BOX, AREA -> new double[]{frame.a().x(), frame.a().y(), frame.a().z(), frame.a().x() + frame.b().x(),
                    frame.a().y() + frame.b().y(), frame.a().z() + frame.b().z()};
            case GHOST -> new double[]{frame.a().x(), frame.a().y(), frame.a().z(), frame.a().x() + 1.0D,
                    frame.a().y() + 1.0D, frame.a().z() + 1.0D};
            case LINE -> new double[]{frame.a().x(), frame.a().y(), frame.a().z(), frame.b().x(), frame.b().y(),
                    frame.b().z()};
            case ENTITY, TEXT, HEALTH_BAR, EDGE, COMPASS -> new double[0];
        };
    }
}
