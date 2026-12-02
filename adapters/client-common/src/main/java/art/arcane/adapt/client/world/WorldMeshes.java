package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Textured surfaces drawn in the world: shells, discs, bands and camera-facing sprites. A caller shows a mesh under a key
 * once per client tick; the frame draws it eased from last tick's values, and a key not shown again is dropped.
 */
public final class WorldMeshes {
    /** Floats per vertex in a batch: x, y, z from the camera, then u, v. */
    public static final int STRIDE = 5;
    private static final double TAU = Math.PI * 2.0D;
    private static final Map<Object, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static volatile long clock;

    private WorldMeshes() {
    }

    /** The quads of one texture this frame. */
    public record Batch(Id texture, float[] vertices, int[] colors) {
    }

    /**
     * One surface. A lathe turns a profile of {@code radii} at {@code heights} round {@code axis}; a sprite is one quad of
     * half-size {@code radii[0]} by {@code heights[0]} facing the camera. Texture u runs round the axis, v down the profile.
     */
    public static final class Mesh {
        private final Id texture;
        private final boolean sprite;
        private Vec3 center;
        private Vec3 axis = new Vec3(0.0D, 1.0D, 0.0D);
        private double[] radii;
        private double[] heights;
        private double[] vs;
        private double[] fades;
        private int segments = 24;
        private double repeat = 1.0D;
        private double u;
        private double v;
        private double turn;
        private int rgb = 0xFFFFFF;
        private double alpha = 1.0D;

        private Mesh(Id texture, boolean sprite, Vec3 center, double[] radii, double[] heights, double[] vs) {
            this.texture = Objects.requireNonNull(texture, "texture");
            this.sprite = sprite;
            this.center = Objects.requireNonNull(center, "center");
            this.radii = radii;
            this.heights = heights;
            this.vs = vs;
            this.fades = new double[radii.length];
            Arrays.fill(this.fades, 1.0D);
        }

        public Mesh tint(int tint) {
            this.rgb = tint & 0xFFFFFF;
            return this;
        }

        public Mesh alpha(double strength) {
            this.alpha = Math.max(0.0D, Math.min(1.0D, strength));
            return this;
        }

        /** Texture offset in whole-texture units; u wraps round the axis. */
        public Mesh scroll(double uOffset, double vOffset) {
            this.u = uOffset;
            this.v = vOffset;
            return this;
        }

        /** Times the texture repeats round the axis. */
        public Mesh repeat(double times) {
            this.repeat = times;
            return this;
        }

        /** Radians turned round the axis, or for a sprite round the line of sight. */
        public Mesh turn(double radians) {
            this.turn = radians;
            return this;
        }

        public Mesh axis(Vec3 direction) {
            double length = Math.sqrt(direction.x() * direction.x() + direction.y() * direction.y() + direction.z() * direction.z());
            if (length > 1.0E-9D) {
                this.axis = new Vec3(direction.x() / length, direction.y() / length, direction.z() / length);
            }
            return this;
        }

        public Mesh segments(int count) {
            this.segments = Math.max(3, Math.min(128, count));
            return this;
        }

        /** Alpha along the profile, one value per profile point. */
        public Mesh fades(double... strengths) {
            if (strengths.length == fades.length) {
                this.fades = strengths.clone();
            }
            return this;
        }

        /** The rows of the texture a sprite or lathe shows, as fractions of its height. */
        public Mesh rows(double top, double bottom) {
            for (int index = 0; index < vs.length; index++) {
                double share = vs.length == 1 ? 0.0D : (double) index / (vs.length - 1);
                vs[index] = top + (bottom - top) * share;
            }
            return this;
        }
    }

    private static final class Entry {
        private Mesh previous;
        private Mesh current;
        private long shown;
    }

    /** A sphere, or with {@code from}/{@code to} in 0 to 1 the part of it between those shares of the way down from its top. */
    public static Mesh sphere(Id texture, Vec3 center, double radius, int rings, double from, double to) {
        int count = Math.max(2, rings);
        double[] radii = new double[count + 1];
        double[] heights = new double[count + 1];
        double[] vs = new double[count + 1];
        for (int ring = 0; ring <= count; ring++) {
            double share = from + (to - from) * ring / count;
            double angle = Math.PI * share;
            radii[ring] = Math.sin(angle) * radius;
            heights[ring] = Math.cos(angle) * radius;
            vs[ring] = share;
        }
        return new Mesh(texture, false, center, radii, heights, vs);
    }

    public static Mesh sphere(Id texture, Vec3 center, double radius) {
        return sphere(texture, center, radius, 12, 0.0D, 1.0D);
    }

    /** A flat ring from {@code inner} to {@code outer}; the texture's top row is the inner edge. */
    public static Mesh disc(Id texture, Vec3 center, double inner, double outer) {
        return new Mesh(texture, false, center, new double[]{inner, outer}, new double[]{0.0D, 0.0D}, new double[]{0.0D, 1.0D});
    }

    /** An upright band from {@code low} to {@code high} above the centre; the texture's top row is the upper edge. */
    public static Mesh band(Id texture, Vec3 center, double radius, double low, double high) {
        return new Mesh(texture, false, center, new double[]{radius, radius}, new double[]{high, low}, new double[]{0.0D, 1.0D});
    }

    /** A surface through any profile, top first. */
    public static Mesh lathe(Id texture, Vec3 center, double[] radii, double[] heights) {
        double[] vs = new double[radii.length];
        for (int index = 0; index < vs.length; index++) {
            vs[index] = vs.length == 1 ? 0.0D : (double) index / (vs.length - 1);
        }
        return new Mesh(texture, false, center, radii.clone(), heights.clone(), vs);
    }

    /** One quad facing the camera, {@code width} by {@code height}. */
    public static Mesh sprite(Id texture, Vec3 center, double width, double height) {
        return new Mesh(texture, true, center, new double[]{width * 0.5D}, new double[]{height * 0.5D}, new double[]{0.0D, 1.0D});
    }

    /** Shows {@code mesh} under {@code key} for this tick. */
    public static void show(Object key, Mesh mesh) {
        Entry entry = ENTRIES.computeIfAbsent(key, (Object ignored) -> new Entry());
        long now = clock;
        synchronized (entry) {
            if (entry.shown != now) {
                entry.previous = entry.shown == now - 1L && comparable(entry.current, mesh) ? entry.current : mesh;
                entry.shown = now;
            }
            entry.current = mesh;
        }
    }

    /** Ends the tick: meshes not shown during it are gone from the next frame on. */
    public static void tick() {
        long ended = clock;
        clock = ended + 1L;
        Iterator<Entry> entries = ENTRIES.values().iterator();
        while (entries.hasNext()) {
            if (entries.next().shown < ended) {
                entries.remove();
            }
        }
    }

    public static void clear() {
        ENTRIES.clear();
    }

    /** This frame's quads by texture, relative to the camera. */
    public static List<Batch> frame(double cameraX, double cameraY, double cameraZ, float partialTick) {
        if (ENTRIES.isEmpty()) {
            return List.of();
        }
        Map<Id, Builder> builders = new LinkedHashMap<>();
        double share = Math.max(0.0D, Math.min(1.0D, partialTick));
        for (Entry entry : ENTRIES.values()) {
            Mesh from;
            Mesh to;
            synchronized (entry) {
                from = entry.previous;
                to = entry.current;
            }
            if (to == null) {
                continue;
            }
            Mesh mesh = from == null || from == to ? to : blend(from, to, share);
            if (mesh.alpha <= 0.004D) {
                continue;
            }
            Builder builder = builders.computeIfAbsent(mesh.texture, (Id ignored) -> new Builder());
            if (mesh.sprite) {
                sprite(builder, mesh, cameraX, cameraY, cameraZ);
            } else {
                lathe(builder, mesh, cameraX, cameraY, cameraZ);
            }
        }
        List<Batch> batches = new ArrayList<>(builders.size());
        for (Map.Entry<Id, Builder> built : builders.entrySet()) {
            if (built.getValue().count > 0) {
                batches.add(built.getValue().batch(built.getKey()));
            }
        }
        return batches;
    }

    private static boolean comparable(Mesh a, Mesh b) {
        return a != null && a.sprite == b.sprite && a.texture.equals(b.texture) && a.radii.length == b.radii.length
                && a.segments == b.segments;
    }

    private static Mesh blend(Mesh a, Mesh b, double t) {
        Mesh mesh = new Mesh(b.texture, b.sprite, new Vec3(mix(a.center.x(), b.center.x(), t), mix(a.center.y(), b.center.y(), t),
                mix(a.center.z(), b.center.z(), t)), mix(a.radii, b.radii, t), mix(a.heights, b.heights, t), mix(a.vs, b.vs, t));
        mesh.fades = mix(a.fades, b.fades, t);
        mesh.axis = b.axis;
        mesh.segments = b.segments;
        mesh.repeat = b.repeat;
        mesh.u = mix(a.u, b.u, t);
        mesh.v = mix(a.v, b.v, t);
        mesh.turn = mix(a.turn, b.turn, t);
        mesh.rgb = b.rgb;
        mesh.alpha = mix(a.alpha, b.alpha, t);
        return mesh;
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double[] mix(double[] a, double[] b, double t) {
        if (a.length != b.length) {
            return b;
        }
        double[] mixed = new double[b.length];
        for (int index = 0; index < b.length; index++) {
            mixed[index] = mix(a[index], b[index], t);
        }
        return mixed;
    }

    private static void lathe(Builder out, Mesh mesh, double cameraX, double cameraY, double cameraZ) {
        Vec3 up = mesh.axis;
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : unit(new Vec3(up.z(), 0.0D, -up.x()));
        Vec3 front = new Vec3(up.y() * side.z() - up.z() * side.y(), up.z() * side.x() - up.x() * side.z(),
                up.x() * side.y() - up.y() * side.x());
        double ox = mesh.center.x() - cameraX;
        double oy = mesh.center.y() - cameraY;
        double oz = mesh.center.z() - cameraZ;
        int segments = mesh.segments;
        int points = mesh.radii.length;
        for (int segment = 0; segment < segments; segment++) {
            double a0 = mesh.turn + TAU * segment / segments;
            double a1 = mesh.turn + TAU * (segment + 1) / segments;
            double u0 = mesh.u + mesh.repeat * segment / segments;
            double u1 = mesh.u + mesh.repeat * (segment + 1) / segments;
            double c0 = Math.cos(a0);
            double s0 = Math.sin(a0);
            double c1 = Math.cos(a1);
            double s1 = Math.sin(a1);
            for (int point = 0; point + 1 < points; point++) {
                int top = color(mesh, mesh.fades[point]);
                int bottom = color(mesh, mesh.fades[point + 1]);
                if ((top >>> 24) == 0 && (bottom >>> 24) == 0) {
                    continue;
                }
                double rt = mesh.radii[point];
                double rb = mesh.radii[point + 1];
                double ht = mesh.heights[point];
                double hb = mesh.heights[point + 1];
                double vt = mesh.vs[point] + mesh.v;
                double vb = mesh.vs[point + 1] + mesh.v;
                out.vertex(ox, oy, oz, side, front, up, rt * c0, rt * s0, ht, u0, vt, top);
                out.vertex(ox, oy, oz, side, front, up, rb * c0, rb * s0, hb, u0, vb, bottom);
                out.vertex(ox, oy, oz, side, front, up, rb * c1, rb * s1, hb, u1, vb, bottom);
                out.vertex(ox, oy, oz, side, front, up, rt * c1, rt * s1, ht, u1, vt, top);
            }
        }
    }

    private static void sprite(Builder out, Mesh mesh, double cameraX, double cameraY, double cameraZ) {
        double ox = mesh.center.x() - cameraX;
        double oy = mesh.center.y() - cameraY;
        double oz = mesh.center.z() - cameraZ;
        double distance = Math.sqrt(ox * ox + oy * oy + oz * oz);
        if (distance < 1.0E-6D) {
            return;
        }
        Vec3 toward = new Vec3(-ox / distance, -oy / distance, -oz / distance);
        Vec3 right = Math.abs(toward.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : unit(new Vec3(toward.z(), 0.0D, -toward.x()));
        Vec3 up = new Vec3(toward.y() * right.z() - toward.z() * right.y(), toward.z() * right.x() - toward.x() * right.z(),
                toward.x() * right.y() - toward.y() * right.x());
        double cos = Math.cos(mesh.turn);
        double sin = Math.sin(mesh.turn);
        double w = mesh.radii[0];
        double h = mesh.heights[0];
        int argb = color(mesh, 1.0D);
        double v0 = mesh.vs[0] + mesh.v;
        double v1 = mesh.vs[mesh.vs.length - 1] + mesh.v;
        double[][] corners = {{-w, h, 0.0D, v0}, {-w, -h, 0.0D, v1}, {w, -h, 1.0D, v1}, {w, h, 1.0D, v0}};
        for (double[] corner : corners) {
            double x = corner[0] * cos - corner[1] * sin;
            double y = corner[0] * sin + corner[1] * cos;
            out.vertex(ox, oy, oz, right, toward, up, x, 0.0D, y, mesh.u + corner[2], corner[3], argb);
        }
    }

    private static int color(Mesh mesh, double fade) {
        int alpha = (int) Math.round(255.0D * Math.max(0.0D, Math.min(1.0D, mesh.alpha * fade)));
        return (alpha << 24) | mesh.rgb;
    }

    private static Vec3 unit(Vec3 vector) {
        double length = Math.sqrt(vector.x() * vector.x() + vector.y() * vector.y() + vector.z() * vector.z());
        return new Vec3(vector.x() / length, vector.y() / length, vector.z() / length);
    }

    private static final class Builder {
        private float[] vertices = new float[STRIDE * 256];
        private int[] colors = new int[256];
        private int count;

        void vertex(double ox, double oy, double oz, Vec3 side, Vec3 front, Vec3 up, double a, double b, double c, double u,
                    double v, int argb) {
            if (count == colors.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                colors = Arrays.copyOf(colors, colors.length * 2);
            }
            int at = count * STRIDE;
            vertices[at] = (float) (ox + side.x() * a + front.x() * b + up.x() * c);
            vertices[at + 1] = (float) (oy + side.y() * a + front.y() * b + up.y() * c);
            vertices[at + 2] = (float) (oz + side.z() * a + front.z() * b + up.z() * c);
            vertices[at + 3] = (float) u;
            vertices[at + 4] = (float) v;
            colors[count] = argb;
            count++;
        }

        Batch batch(Id texture) {
            return new Batch(texture, Arrays.copyOf(vertices, count * STRIDE), Arrays.copyOf(colors, count));
        }
    }
}
