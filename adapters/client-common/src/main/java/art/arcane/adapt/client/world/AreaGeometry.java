package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The geometry of one work area as the world pass draws it, shown where it meets the world rather than as a box: a
 * line inlaid in the ground along its perimeter with a tick at every block, L brackets at its corners, a curtain of
 * light rising from that line and from the vertical edges that is gone a block and a half up, and the roof by its edges
 * and corners alone. The area in focus gets all of it; the others only their perimeter line and corners, faintly.
 */
public final class AreaGeometry {
    static final double LIFT = 0.02D;
    static final double CURTAIN = 1.5D;
    static final double ARM = 0.4D;
    static final double TICK = 0.22D;
    static final double SWEEP_SECONDS = 5.0D;
    static final double SWEEP_TRAVEL = 3.0D;
    static final double SCAN_SECONDS = 4.0D;
    static final double VALANCE_FROM = 4.0D;
    private static final double CURTAIN_KNEE = 0.4D;
    private static final double INLAY = 0.45D;
    private static final double EDGE_GLOW = 0.4D;
    private static final double VALANCE = 0.75D;
    private static final double SWEEP_LENGTH = 1.6D;
    private static final int SWEEP_PIECES = 6;
    private static final double SCAN_HALF = 0.3D;
    private static final double LINE_PIXELS = 3.0D;
    private static final double FAINT_LINE_PIXELS = 2.0D;
    private static final double TICK_PIXELS = 2.0D;
    private static final double ARM_PIXELS = 7.0D;
    private static final double FAINT_ARM_PIXELS = 4.0D;
    private static final double VERTICAL_PIXELS = 2.5D;
    private static final double ROOF_PIXELS = 2.0D;
    private static final double ROOF_ARM_PIXELS = 5.0D;
    private static final double SWEEP_PIXELS = 5.0D;
    private static final double SCAN_PIXELS = 2.0D;
    private static final float CENTRE_UV = 0.5F;

    private AreaGeometry() {
    }

    /** One area: its lowest corner, its size, its RGB colour and whether it is the area being edited. */
    public record Box(double x, double y, double z, double sizeX, double sizeY, double sizeZ, int rgb, boolean edited) {
        public double maxX() {
            return x + sizeX;
        }

        public double maxY() {
            return y + sizeY;
        }

        public double maxZ() {
            return z + sizeZ;
        }

        /** This box moved {@code share} of the way toward {@code next}. */
        public Box toward(Box next, double share) {
            double t = Math.max(0.0D, Math.min(1.0D, share));
            return new Box(mix(x, next.x, t), mix(y, next.y, t), mix(z, next.z, t), mix(sizeX, next.sizeX, t),
                    mix(sizeY, next.sizeY, t), mix(sizeZ, next.sizeZ, t), next.rgb, next.edited);
        }
    }

    /** Where the ground meets the area in each column, x-major, NaN where no ground lies inside it. */
    public record Footprint(int x, int z, int sizeX, int sizeZ, double[] surface) {
        public static Footprint none() {
            return new Footprint(0, 0, 0, 0, new double[0]);
        }

        public double at(int column, int row) {
            if (column < 0 || row < 0 || column >= sizeX || row >= sizeZ) {
                return Double.NaN;
            }
            return surface[column * sizeZ + row];
        }
    }

    /**
     * One block-long piece of the perimeter at the height of the ground inside it, running round the area from its
     * lowest corner along +x, then +z, -x and -z; {@code inX} and {@code inZ} point into the area, {@code first}
     * marks the piece that starts a side.
     */
    public record Piece(double x1, double z1, double x2, double z2, double y, double inX, double inZ, boolean first) {
        double length() {
            return Math.hypot(x2 - x1, z2 - z1);
        }
    }

    /** Whether the camera stands strictly inside the box. */
    public static boolean inside(Box box, double cameraX, double cameraY, double cameraZ) {
        return cameraX > box.x() && cameraX < box.maxX() && cameraY > box.y() && cameraY < box.maxY()
                && cameraZ > box.z() && cameraZ < box.maxZ();
    }

    /**
     * The perimeter as {@link Piece}s, each {@code lift} above the ground half a block inside it, or above the box's
     * floor where the ground there lies outside the box.
     */
    public static List<Piece> perimeter(Box box, Footprint ground, double lift) {
        double[][] starts = {{box.x(), box.z()}, {box.maxX(), box.z()}, {box.maxX(), box.maxZ()}, {box.x(), box.maxZ()}};
        double[][] directions = {{1.0D, 0.0D}, {0.0D, 1.0D}, {-1.0D, 0.0D}, {0.0D, -1.0D}};
        double[] spans = {box.sizeX(), box.sizeZ(), box.sizeX(), box.sizeZ()};
        List<Piece> pieces = new ArrayList<>();
        for (int side = 0; side < 4; side++) {
            double[] start = starts[side];
            double[] direction = directions[side];
            double inX = -direction[1];
            double inZ = direction[0];
            int count = Math.max(1, (int) Math.round(spans[side]));
            double step = spans[side] / count;
            for (int index = 0; index < count; index++) {
                double x1 = start[0] + direction[0] * step * index;
                double z1 = start[1] + direction[1] * step * index;
                double x2 = x1 + direction[0] * step;
                double z2 = z1 + direction[1] * step;
                double sampleX = (x1 + x2) / 2.0D + inX * 0.5D;
                double sampleZ = (z1 + z2) / 2.0D + inZ * 0.5D;
                double surface = ground.at((int) Math.floor(sampleX) - ground.x(), (int) Math.floor(sampleZ) - ground.z());
                double y = (Double.isNaN(surface) ? box.y() : surface) + lift;
                pieces.add(new Piece(x1, z1, x2, z2, y, inX, inZ, index == 0));
            }
        }
        return pieces;
    }

    /** The line along the perimeter, stepping up and down with the ground; thick and bright in focus, thin and faint out of it. */
    public static void footprint(List<double[]> out, List<Piece> pieces, int rgb, double strength, boolean focused) {
        int argb = argb(lighter(rgb, 0.25D), (focused ? 0.95D : 0.4D) * strength);
        double width = focused ? LINE_PIXELS : FAINT_LINE_PIXELS;
        for (int index = 0; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            out.add(new double[]{piece.x1(), piece.y(), piece.z1(), piece.x2(), piece.y(), piece.z2(), argb, width});
            Piece next = pieces.get((index + 1) % pieces.size());
            if (Math.abs(next.y() - piece.y()) > 1.0E-3D) {
                out.add(new double[]{piece.x2(), piece.y(), piece.z2(), piece.x2(), next.y(), piece.z2(), argb, width});
            }
        }
    }

    /** A glow lying on the ground along the inside of the perimeter line, fading to nothing {@link #INLAY} inward. */
    public static void inlay(Quads out, List<Piece> pieces, int rgb, double strength) {
        int outer = argb(rgb, 0.42D * strength);
        int inner = argb(rgb, 0.0D);
        for (Piece piece : pieces) {
            double y = piece.y() - LIFT * 0.5D;
            out.vertex(piece.x1(), y, piece.z1(), outer);
            out.vertex(piece.x2(), y, piece.z2(), outer);
            out.vertex(piece.x2() + piece.inX() * INLAY, y, piece.z2() + piece.inZ() * INLAY, inner);
            out.vertex(piece.x1() + piece.inX() * INLAY, y, piece.z1() + piece.inZ() * INLAY, inner);
        }
    }

    /** A short tick into the area at every block boundary along the perimeter, so its size can be counted. */
    public static void ticks(List<double[]> out, List<Piece> pieces, int rgb, double strength) {
        int argb = argb(lighter(rgb, 0.25D), 0.85D * strength);
        for (Piece piece : pieces) {
            if (!piece.first()) {
                out.add(new double[]{piece.x1(), piece.y(), piece.z1(), piece.x1() + piece.inX() * TICK, piece.y(),
                        piece.z1() + piece.inZ() * TICK, argb, TICK_PIXELS});
            }
        }
    }

    /** An L bracket on the ground at each corner, its arms {@link #ARM} along both sides. */
    public static void corners(List<double[]> out, List<Piece> pieces, int rgb, double strength, boolean focused) {
        int argb = argb(lighter(rgb, 0.3D), (focused ? 1.0D : 0.6D) * strength);
        double width = focused ? ARM_PIXELS : FAINT_ARM_PIXELS;
        for (int index = 0; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            if (!piece.first()) {
                continue;
            }
            Piece before = pieces.get((index + pieces.size() - 1) % pieces.size());
            double y = piece.y();
            double reachOut = Math.min(ARM, piece.length() * 0.45D);
            double reachBack = Math.min(ARM, before.length() * 0.45D);
            double alongX = (piece.x2() - piece.x1()) / piece.length();
            double alongZ = (piece.z2() - piece.z1()) / piece.length();
            double backX = (before.x1() - before.x2()) / before.length();
            double backZ = (before.z1() - before.z2()) / before.length();
            out.add(new double[]{piece.x1(), y, piece.z1(), piece.x1() + alongX * reachOut, y, piece.z1() + alongZ * reachOut, argb, width});
            out.add(new double[]{piece.x1(), before.y(), piece.z1(), piece.x1() + backX * reachBack, before.y(),
                    piece.z1() + backZ * reachBack, argb, width});
        }
    }

    /**
     * The curtain rising from the perimeter: strongest at the ground and gone {@link #CURTAIN} up, or at the roof if
     * that comes first. It eases out fast over the first {@link #CURTAIN_KNEE}, then slowly.
     */
    public static void curtain(Quads out, List<Piece> pieces, Box box, int rgb, double strength) {
        int base = argb(rgb, 0.5D * strength);
        int knee = argb(rgb, 0.18D * strength);
        int clear = argb(rgb, 0.0D);
        for (Piece piece : pieces) {
            double height = Math.min(CURTAIN, box.maxY() - piece.y());
            if (height <= 0.0D) {
                continue;
            }
            double middle = piece.y() + Math.min(CURTAIN_KNEE, height);
            wall(out, piece, piece.y(), middle, base, knee);
            if (height > CURTAIN_KNEE) {
                wall(out, piece, middle, piece.y() + height, knee, clear);
            }
        }
    }

    /**
     * Light on both faces beside each vertical edge, fading to nothing {@link #EDGE_GLOW} toward the middle of the face
     * and thinning toward the roof.
     */
    public static void edgeGlow(Quads out, List<Piece> pieces, Box box, int rgb, double strength) {
        int edge = argb(rgb, 0.24D * strength);
        int high = argb(rgb, 0.06D * strength);
        int clear = argb(rgb, 0.0D);
        for (int index = 0; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            if (!piece.first()) {
                continue;
            }
            Piece before = pieces.get((index + pieces.size() - 1) % pieces.size());
            double top = box.maxY();
            glowStrip(out, piece.x1(), piece.z1(), piece.y(), top, (piece.x2() - piece.x1()) / piece.length(),
                    (piece.z2() - piece.z1()) / piece.length(), Math.min(EDGE_GLOW, piece.length() * 0.5D), edge, high, clear);
            glowStrip(out, piece.x1(), piece.z1(), before.y(), top, (before.x1() - before.x2()) / before.length(),
                    (before.z1() - before.z2()) / before.length(), Math.min(EDGE_GLOW, before.length() * 0.5D), edge, high, clear);
        }
    }

    /** The four vertical edges, from the ground at each corner to the roof. */
    public static void verticals(List<double[]> out, List<Piece> pieces, Box box, int rgb, double strength) {
        int argb = argb(lighter(rgb, 0.15D), 0.85D * strength);
        for (Piece piece : pieces) {
            if (piece.first() && piece.y() < box.maxY()) {
                out.add(new double[]{piece.x1(), piece.y(), piece.z1(), piece.x1(), box.maxY(), piece.z1(), argb, VERTICAL_PIXELS});
            }
        }
    }

    /** The roof's four edges and a bracket at each of its corners reaching along both edges and down. */
    public static void roof(List<double[]> out, Box box, int rgb, double strength) {
        int edge = argb(lighter(rgb, 0.15D), 0.55D * strength);
        int arm = argb(lighter(rgb, 0.3D), 0.95D * strength);
        double y = box.maxY();
        double[][] corners = {{box.x(), box.z()}, {box.maxX(), box.z()}, {box.maxX(), box.maxZ()}, {box.x(), box.maxZ()}};
        double reachX = Math.min(ARM, box.sizeX() * 0.45D);
        double reachZ = Math.min(ARM, box.sizeZ() * 0.45D);
        double reachY = Math.min(ARM, box.sizeY() * 0.45D);
        for (int corner = 0; corner < corners.length; corner++) {
            double[] from = corners[corner];
            double[] to = corners[(corner + 1) % corners.length];
            out.add(new double[]{from[0], y, from[1], to[0], y, to[1], edge, ROOF_PIXELS});
            double towardX = from[0] == box.x() ? reachX : -reachX;
            double towardZ = from[1] == box.z() ? reachZ : -reachZ;
            out.add(new double[]{from[0], y, from[1], from[0] + towardX, y, from[1], arm, ROOF_ARM_PIXELS});
            out.add(new double[]{from[0], y, from[1], from[0], y, from[1] + towardZ, arm, ROOF_ARM_PIXELS});
            out.add(new double[]{from[0], y, from[1], from[0], y - reachY, from[1], arm, ROOF_ARM_PIXELS});
        }
    }

    /** For an area more than {@link #VALANCE_FROM} tall above its ground, a short curtain hanging from the roof edges. */
    public static void valance(Quads out, List<Piece> pieces, Box box, int rgb, double strength) {
        int top = argb(rgb, 0.3D * strength);
        int clear = argb(rgb, 0.0D);
        for (Piece piece : pieces) {
            if (box.maxY() - piece.y() > VALANCE_FROM) {
                wall(out, piece, box.maxY(), box.maxY() - VALANCE, top, clear);
            }
        }
    }

    /**
     * A soft highlight that runs once round the perimeter over {@link #SWEEP_TRAVEL} seconds of every
     * {@link #SWEEP_SECONDS}, rising and fading at either end of its lap.
     */
    public static void sweep(List<double[]> out, List<Piece> pieces, int rgb, double strength, double seconds) {
        double time = seconds % SWEEP_SECONDS;
        if (time >= SWEEP_TRAVEL || pieces.isEmpty()) {
            return;
        }
        double share = time / SWEEP_TRAVEL;
        double eased = share * share * (3.0D - 2.0D * share);
        double total = 0.0D;
        for (Piece piece : pieces) {
            total += piece.length();
        }
        double head = eased * total;
        double presence = Math.sin(Math.PI * share);
        int color = lighter(rgb, 0.6D);
        double step = SWEEP_LENGTH / SWEEP_PIECES;
        for (int part = 0; part < SWEEP_PIECES; part++) {
            double from = head - step * (part + 1);
            double to = head - step * part;
            double tent = 1.0D - Math.abs((part + 0.5D) / SWEEP_PIECES * 2.0D - 1.0D);
            int argb = argb(color, 0.9D * strength * presence * (0.35D + 0.65D * tent));
            if ((argb >>> 24) == 0) {
                continue;
            }
            double[] start = along(pieces, from, total);
            double[] end = along(pieces, to, total);
            out.add(new double[]{start[0], start[1], start[2], end[0], end[1], end[2], argb, SWEEP_PIXELS});
        }
    }

    /**
     * While the area is edited, a band of light that climbs its walls from the ground to the roof once every
     * {@link #SCAN_SECONDS}; nothing otherwise.
     */
    public static void scan(Quads quads, List<double[]> lines, List<Piece> pieces, Box box, int rgb, double strength, double seconds) {
        if (!box.edited() || pieces.isEmpty()) {
            return;
        }
        double floor = Double.MAX_VALUE;
        for (Piece piece : pieces) {
            floor = Math.min(floor, piece.y());
        }
        if (floor >= box.maxY()) {
            return;
        }
        double phase = (seconds / SCAN_SECONDS) % 1.0D;
        double y = floor + (box.maxY() - floor) * phase;
        double presence = Math.sin(Math.PI * phase);
        int line = argb(lighter(rgb, 0.5D), 0.7D * strength * presence);
        int glow = argb(rgb, 0.22D * strength * presence);
        int clear = argb(rgb, 0.0D);
        if ((line >>> 24) == 0) {
            return;
        }
        double low = Math.max(floor, y - SCAN_HALF);
        double high = Math.min(box.maxY(), y + SCAN_HALF);
        for (Piece piece : pieces) {
            if (y < piece.y()) {
                continue;
            }
            lines.add(new double[]{piece.x1(), y, piece.z1(), piece.x2(), y, piece.z2(), line, SCAN_PIXELS});
            wall(quads, piece, y, Math.max(low, piece.y()), glow, clear);
            wall(quads, piece, y, high, glow, clear);
        }
    }

    /** The point {@code distance} along the perimeter, wrapping round it. */
    static double[] along(List<Piece> pieces, double distance, double total) {
        double left = ((distance % total) + total) % total;
        for (Piece piece : pieces) {
            double length = piece.length();
            if (left <= length) {
                double t = length <= 0.0D ? 0.0D : left / length;
                return new double[]{mix(piece.x1(), piece.x2(), t), piece.y(), mix(piece.z1(), piece.z2(), t)};
            }
            left -= length;
        }
        Piece last = pieces.get(pieces.size() - 1);
        return new double[]{last.x2(), last.y(), last.z2()};
    }

    private static void wall(Quads out, Piece piece, double fromY, double toY, int fromColor, int toColor) {
        out.vertex(piece.x1(), fromY, piece.z1(), fromColor);
        out.vertex(piece.x2(), fromY, piece.z2(), fromColor);
        out.vertex(piece.x2(), toY, piece.z2(), toColor);
        out.vertex(piece.x1(), toY, piece.z1(), toColor);
    }

    private static void glowStrip(Quads out, double x, double z, double bottom, double top, double alongX, double alongZ,
                                  double width, int edge, int high, int clear) {
        if (top <= bottom) {
            return;
        }
        out.vertex(x, bottom, z, edge);
        out.vertex(x + alongX * width, bottom, z + alongZ * width, clear);
        out.vertex(x + alongX * width, top, z + alongZ * width, clear);
        out.vertex(x, top, z, high);
    }

    /** {@code rgb} with {@code share} of the way to white. */
    static int lighter(int rgb, double share) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        red = (int) Math.round(red + (255 - red) * share);
        green = (int) Math.round(green + (255 - green) * share);
        blue = (int) Math.round(blue + (255 - blue) * share);
        return (red << 16) | (green << 8) | blue;
    }

    static int argb(int rgb, double alpha) {
        int value = (int) Math.round(255.0D * Math.max(0.0D, Math.min(1.0D, alpha)));
        return (value << 24) | (rgb & 0xFFFFFF);
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Untextured quads, four vertices each, placed round the first vertex's point as one world mesh batch. */
    public static final class Quads {
        private float[] vertices = new float[WorldMeshes.STRIDE * 64];
        private int[] colors = new int[64];
        private int count;
        private boolean placed;
        private double originX;
        private double originY;
        private double originZ;

        public void vertex(double x, double y, double z, int argb) {
            if (!placed) {
                originX = x;
                originY = y;
                originZ = z;
                placed = true;
            }
            if (count == colors.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                colors = Arrays.copyOf(colors, colors.length * 2);
            }
            int at = count * WorldMeshes.STRIDE;
            vertices[at] = (float) (x - originX);
            vertices[at + 1] = (float) (y - originY);
            vertices[at + 2] = (float) (z - originZ);
            vertices[at + 3] = CENTRE_UV;
            vertices[at + 4] = CENTRE_UV;
            colors[count] = argb;
            count++;
        }

        public int vertices() {
            return count;
        }

        /** The quads as a batch over {@code texture}'s centre, or null when there are none. */
        public WorldMeshes.Batch batch(Id texture) {
            if (count == 0) {
                return null;
            }
            return new WorldMeshes.Batch(texture, originX, originY, originZ, Arrays.copyOf(vertices, count * WorldMeshes.STRIDE),
                    Arrays.copyOf(colors, count));
        }
    }
}
