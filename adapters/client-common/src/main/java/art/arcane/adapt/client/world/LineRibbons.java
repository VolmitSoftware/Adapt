package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Id;

import java.util.Arrays;
import java.util.List;

/**
 * World line segments as camera-facing ribbons, drawn as ordinary translucent geometry so shader packs render them like
 * any other surface. Each segment is one quad whose side lies across both the segment and the line of sight, as wide in
 * pixels at any distance as the line asked for; segments that continue one another share a mitred edge, so a curve has
 * no gaps and no doubled alpha at its joins.
 */
public final class LineRibbons {
    /** White across the ribbon, its outer texels half alpha so wide ribbons get a soft edge. */
    public static final Id TEXTURE = Id.adapt("textures/fx/line.png");
    /** Pixels wide a line with no eighth value is drawn. */
    public static final double DEFAULT_WIDTH = 2.0D;
    static final double MITER_LIMIT = 2.0D;
    static final double JOIN_DISTANCE_SQUARED = 1.0E-8D;
    static final double SHARPEST_JOIN = -0.5D;
    static final double NEAREST_DEPTH = 0.05D;
    private static final double TINY = 1.0E-12D;

    private LineRibbons() {
    }

    /**
     * The camera for one frame: the unit vector it looks along and the world size of one screen pixel at one block in
     * front of it.
     */
    public record View(double forwardX, double forwardY, double forwardZ, double pixel) {
        /**
         * A view along {@code forward}, of any length, through a projection whose vertical focal length (its second
         * diagonal term) is {@code focal}, on a framebuffer {@code height} pixels tall.
         */
        public static View ofFocal(double forwardX, double forwardY, double forwardZ, double focal, int height) {
            double length = Math.sqrt(forwardX * forwardX + forwardY * forwardY + forwardZ * forwardZ);
            double scale = length > TINY ? 1.0D / length : 0.0D;
            return new View(forwardX * scale, forwardY * scale, forwardZ * scale,
                    2.0D / (Math.max(1.0E-6D, Math.abs(focal)) * Math.max(1, height)));
        }

        /** A view of {@code fovDegrees} vertical field of view on a framebuffer {@code height} pixels tall. */
        public static View of(double forwardX, double forwardY, double forwardZ, double fovDegrees, int height) {
            return new View(forwardX, forwardY, forwardZ,
                    2.0D * Math.tan(Math.toRadians(fovDegrees) * 0.5D) / Math.max(1, height));
        }
    }

    /**
     * The ribbons of {@code lines} ({x1, y1, z1, x2, y2, z2, argb, width in pixels}, width optional) as seen from the
     * camera at {@code cameraX, cameraY, cameraZ}, or null when nothing shows. The batch's origin is where the first
     * drawn line starts.
     */
    public static WorldMeshes.Batch build(List<double[]> lines, double cameraX, double cameraY, double cameraZ, View view) {
        int count = lines.size();
        if (count == 0) {
            return null;
        }
        Builder out = new Builder(count);
        double[] camera = {cameraX, cameraY, cameraZ};
        double[] shift = null;
        double[] from = new double[6];
        double[] to = new double[6];
        int start = 0;
        while (start < count) {
            if (!drawable(lines.get(start))) {
                start++;
                continue;
            }
            if (shift == null) {
                double[] first = lines.get(start);
                out.origin(first[0], first[1], first[2]);
                shift = new double[]{cameraX - first[0], cameraY - first[1], cameraZ - first[2]};
            }
            int end = start + 1;
            while (end < count && joined(lines.get(end - 1), lines.get(end))) {
                end++;
            }
            boolean closed = end - start >= 3 && joined(lines.get(end - 1), lines.get(start));
            int segments = end - start;
            edge(lines, start, end, closed, 0, camera, shift, view, from);
            for (int segment = 0; segment < segments; segment++) {
                edge(lines, start, end, closed, segment + 1, camera, shift, view, to);
                int argb = (int) (long) lines.get(start + segment)[6];
                if ((argb >>> 24) != 0) {
                    out.quad(from, to, argb);
                }
                double[] swap = from;
                from = to;
                to = swap;
            }
            start = end;
        }
        return out.count == 0 ? null : out.batch();
    }

    private static boolean drawable(double[] line) {
        double dx = line[3] - line[0];
        double dy = line[4] - line[1];
        double dz = line[5] - line[2];
        return dx * dx + dy * dy + dz * dz > TINY;
    }

    /** Whether {@code next} carries on from where {@code previous} ends without turning back on itself. */
    private static boolean joined(double[] previous, double[] next) {
        if (!drawable(previous) || !drawable(next)) {
            return false;
        }
        double gx = next[0] - previous[3];
        double gy = next[1] - previous[4];
        double gz = next[2] - previous[5];
        if (gx * gx + gy * gy + gz * gz > JOIN_DISTANCE_SQUARED) {
            return false;
        }
        double ax = previous[3] - previous[0];
        double ay = previous[4] - previous[1];
        double az = previous[5] - previous[2];
        double bx = next[3] - next[0];
        double by = next[4] - next[1];
        double bz = next[5] - next[2];
        double cos = (ax * bx + ay * by + az * bz) / Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
        return cos >= SHARPEST_JOIN;
    }

    private static double width(double[] line) {
        return line.length > 7 ? line[7] : DEFAULT_WIDTH;
    }

    /**
     * Writes the left and right corners at point {@code point} of the chain {@code start} to {@code end} into
     * {@code out}: placed by the line of sight from {@code camera}, then moved by {@code shift} to the batch origin.
     */
    private static void edge(List<double[]> lines, int start, int end, boolean closed, int point, double[] camera,
                             double[] shift, View view, double[] out) {
        int segments = end - start;
        int previous = point > 0 ? start + point - 1 : closed ? end - 1 : -1;
        int next = point < segments ? start + point : closed ? start : -1;
        double[] anchor = point < segments || closed ? lines.get(next) : lines.get(previous);
        int offset = point < segments || closed ? 0 : 3;
        double px = anchor[offset] - camera[0];
        double py = anchor[offset + 1] - camera[1];
        double pz = anchor[offset + 2] - camera[2];

        double tx = 0.0D;
        double ty = 0.0D;
        double tz = 0.0D;
        double width = 0.0D;
        int sides = 0;
        double[] before = previous >= 0 ? lines.get(previous) : null;
        double[] after = next >= 0 ? lines.get(next) : null;
        if (before != null) {
            double length = Math.sqrt(squared(before[3] - before[0], before[4] - before[1], before[5] - before[2]));
            tx += (before[3] - before[0]) / length;
            ty += (before[4] - before[1]) / length;
            tz += (before[5] - before[2]) / length;
            width += width(before);
            sides++;
        }
        if (after != null) {
            double length = Math.sqrt(squared(after[3] - after[0], after[4] - after[1], after[5] - after[2]));
            double ax = (after[3] - after[0]) / length;
            double ay = (after[4] - after[1]) / length;
            double az = (after[5] - after[2]) / length;
            if (before != null && squared(tx + ax, ty + ay, tz + az) < 1.0E-6D) {
                tx = 0.0D;
                ty = 0.0D;
                tz = 0.0D;
            }
            tx += ax;
            ty += ay;
            tz += az;
            width += width(after);
            sides++;
        }
        width /= sides;

        double sx = ty * pz - tz * py;
        double sy = tz * px - tx * pz;
        double sz = tx * py - ty * px;
        double sideLength = Math.sqrt(squared(sx, sy, sz));
        double tangentLength = Math.sqrt(squared(tx, ty, tz));
        double reach = Math.sqrt(squared(px, py, pz));
        if (sideLength <= 1.0E-6D * tangentLength * reach) {
            sx = ty * view.forwardZ() - tz * view.forwardY();
            sy = tz * view.forwardX() - tx * view.forwardZ();
            sz = tx * view.forwardY() - ty * view.forwardX();
            sideLength = Math.sqrt(squared(sx, sy, sz));
            if (sideLength <= 1.0E-6D * tangentLength) {
                sx = -view.forwardZ();
                sy = 0.0D;
                sz = view.forwardX();
                sideLength = Math.sqrt(squared(sx, sy, sz));
                if (sideLength <= 1.0E-6D) {
                    sx = 1.0D;
                    sz = 0.0D;
                    sideLength = 1.0D;
                }
            }
        }
        sx /= sideLength;
        sy /= sideLength;
        sz /= sideLength;

        double depth = Math.max(NEAREST_DEPTH, px * view.forwardX() + py * view.forwardY() + pz * view.forwardZ());
        double half = 0.5D * width * view.pixel() * depth;
        if (before != null && after != null) {
            double bx = before[3] - before[0];
            double by = before[4] - before[1];
            double bz = before[5] - before[2];
            double ox = by * pz - bz * py;
            double oy = bz * px - bx * pz;
            double oz = bx * py - by * px;
            double own = Math.sqrt(squared(ox, oy, oz));
            if (own > TINY) {
                double cos = Math.abs(sx * ox + sy * oy + sz * oz) / own;
                half /= Math.max(cos, 1.0D / MITER_LIMIT);
            }
        }
        out[0] = px + sx * half + shift[0];
        out[1] = py + sy * half + shift[1];
        out[2] = pz + sz * half + shift[2];
        out[3] = px - sx * half + shift[0];
        out[4] = py - sy * half + shift[1];
        out[5] = pz - sz * half + shift[2];
    }

    private static double squared(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    private static final class Builder {
        private float[] vertices;
        private int[] colors;
        private int count;
        private double originX;
        private double originY;
        private double originZ;

        Builder(int segments) {
            this.vertices = new float[segments * 4 * WorldMeshes.STRIDE];
            this.colors = new int[segments * 4];
        }

        void origin(double x, double y, double z) {
            originX = x;
            originY = y;
            originZ = z;
        }

        void quad(double[] from, double[] to, int argb) {
            vertex(from[0], from[1], from[2], 0.0F, 0.0F, argb);
            vertex(from[3], from[4], from[5], 1.0F, 0.0F, argb);
            vertex(to[3], to[4], to[5], 1.0F, 1.0F, argb);
            vertex(to[0], to[1], to[2], 0.0F, 1.0F, argb);
        }

        private void vertex(double x, double y, double z, float u, float v, int argb) {
            if (count == colors.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                colors = Arrays.copyOf(colors, colors.length * 2);
            }
            int at = count * WorldMeshes.STRIDE;
            vertices[at] = (float) x;
            vertices[at + 1] = (float) y;
            vertices[at + 2] = (float) z;
            vertices[at + 3] = u;
            vertices[at + 4] = v;
            colors[count] = argb;
            count++;
        }

        WorldMeshes.Batch batch() {
            return new WorldMeshes.Batch(TEXTURE, originX, originY, originZ,
                    count * WorldMeshes.STRIDE == vertices.length ? vertices : Arrays.copyOf(vertices, count * WorldMeshes.STRIDE),
                    count == colors.length ? colors : Arrays.copyOf(colors, count));
        }
    }
}
