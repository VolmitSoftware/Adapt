package art.arcane.adapt.client.world;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;

/**
 * Textured surfaces drawn in the world: shells, discs, bands and camera-facing sprites. A caller shows a mesh under a key
 * once per client tick; the frame draws it eased from last tick's values, and a key not shown again is dropped.
 */
public final class WorldMeshes {
    /** Floats per vertex in a batch: x, y, z from the batch origin, then u, v. */
    public static final int STRIDE = 5;
    private static final double TAU = Math.PI * 2.0D;
    private static final Map<Object, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final Map<Object, Played> PLAYED = new ConcurrentHashMap<>();
    private static volatile long clock;

    private WorldMeshes() {
    }

    /**
     * The quads of one texture this frame, placed the way an entity is: the vertices sit round a world origin, and the
     * draw moves the pose from the camera to that origin.
     */
    public record Batch(Id texture, double originX, double originY, double originZ, float[] vertices, int[] colors) {
    }

    /**
     * One surface. A lathe turns a profile of {@code radii} at {@code heights} round {@code axis}; a sprite is one quad of
     * half-size {@code radii[0]} by {@code heights[0]} facing the camera. Texture u runs round the axis, v down the profile.
     */
    public static final class Mesh {
        private final Id texture;
        private final boolean sprite;
        private SurfaceProfile profile;
        private List<FxPiece.Cut> cuts;
        private Vec3[] ribbon;
        private Quat rotation;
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
        private boolean upright;
        private int rgb = 0xFFFFFF;
        private double alpha = 1.0D;
        private double climb;
        private double sweepFrom;
        private double sweepTo = TAU;
        private double fadeIn;
        private double fadeOut;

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

        /** Keeps a sprite standing: it turns only round the vertical to face the camera. */
        public Mesh upright() {
            this.upright = true;
            return this;
        }

        public Mesh axis(Vec3 direction) {
            double length = Math.sqrt(direction.x() * direction.x() + direction.y() * direction.y() + direction.z() * direction.z());
            if (length > 1.0E-9D) {
                this.axis = new Vec3(direction.x() / length, direction.y() / length, direction.z() / length);
            }
            return this;
        }

        /** Blocks a lathe rises along its axis over its {@link #sweep}; a sweep past a full turn winds it into a coil. */
        public Mesh climb(double blocks) {
            this.climb = blocks;
            return this;
        }

        /** Cut a decorative surface into uneven panels without changing its outer reach. */
        public Mesh panels(SurfaceProfile profile) {
            this.profile = profile;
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

        /** Turns a {@link #card} so its width runs along {@code direction}, read against the axis already set. */
        public Mesh across(Vec3 direction) {
            Vec3 up = axis;
            Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : unit(new Vec3(up.z(), 0.0D, -up.x()));
            Vec3 front = new Vec3(up.y() * side.z() - up.z() * side.y(), up.z() * side.x() - up.x() * side.z(),
                    up.x() * side.y() - up.y() * side.x());
            double onSide = direction.x() * side.x() + direction.y() * side.y() + direction.z() * side.z();
            double onFront = direction.x() * front.x() + direction.y() * front.y() + direction.z() * front.z();
            if (onSide * onSide + onFront * onFront > 1.0E-12D) {
                this.turn = Math.atan2(onFront, onSide);
            }
            return this;
        }

        /**
         * Keeps only the part of a lathe between two angles round its axis, in radians; the texture runs along that part
         * {@link #repeat} times. Angle zero points along +x for an upright axis and turns toward -z; for a level axis
         * it lies level and turns upward.
         */
        public Mesh sweep(double from, double to) {
            this.sweepFrom = from;
            this.sweepTo = to;
            return this;
        }

        /** Shares of a sweep, from its start and from its end, over which it fades in and out. */
        public Mesh ends(double start, double end) {
            this.fadeIn = Math.max(0.0D, Math.min(1.0D, start));
            this.fadeOut = Math.max(0.0D, Math.min(1.0D, end));
            return this;
        }

        /** A copy at {@code share} of its strength, drawn in toward its centre as it weakens and moved by {@code shift}. */
        public Mesh released(double share, Vec3 shift) {
            double strength = Math.max(0.0D, Math.min(1.0D, share));
            double size = 0.8D + 0.2D * strength;
            Mesh mesh = blend(this, this, 0.0D);
            mesh.center = center.add(shift.x(), shift.y(), shift.z());
            for (int index = 0; index < mesh.radii.length; index++) {
                mesh.radii[index] *= size;
            }
            for (int index = 0; index < mesh.heights.length; index++) {
                mesh.heights[index] *= size;
            }
            mesh.alpha = alpha * strength;
            return mesh;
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

    /** A surface that plays by itself: its mesh at each age until {@code ticks}. */
    private static final class Played {
        private final int ticks;
        private final IntFunction<Mesh> frames;
        private int age;

        private Played(int ticks, IntFunction<Mesh> frames) {
            this.ticks = ticks;
            this.frames = frames;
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

    /**
     * Part of a flat ring between the angles {@code from} and {@code to}, in radians as {@link Mesh#sweep} reads them;
     * {@link Mesh#axis} stands it up. The texture runs along the arc, its top row the inner edge.
     */
    public static Mesh arc(Id texture, Vec3 center, double inner, double outer, double from, double to) {
        return disc(texture, center, inner, outer).sweep(from, to);
    }

    /** Part of an upright band between the angles {@code from} and {@code to}; the texture runs along the arc. */
    public static Mesh arcBand(Id texture, Vec3 center, double radius, double low, double high, double from, double to) {
        return band(texture, center, radius, low, high).sweep(from, to);
    }

    /** A surface through any profile, top first. */
    public static Mesh lathe(Id texture, Vec3 center, double[] radii, double[] heights) {
        double[] vs = new double[radii.length];
        for (int index = 0; index < vs.length; index++) {
            vs[index] = vs.length == 1 ? 0.0D : (double) index / (vs.length - 1);
        }
        return new Mesh(texture, false, center, radii.clone(), heights.clone(), vs);
    }

    /**
     * A flat card through a profile, top first: {@code halfWidths[i]} either side of the axis at {@code heights[i]} along
     * it. Texture u runs across the width, v down the profile; {@link Mesh#across} sets which way the width lies.
     */
    public static Mesh card(Id texture, Vec3 center, double[] halfWidths, double[] heights) {
        Mesh mesh = lathe(texture, center, halfWidths, heights);
        mesh.segments = 1;
        return mesh.sweep(0.0D, Math.PI);
    }

    /** One quad facing the camera, {@code width} by {@code height}. */
    public static Mesh sprite(Id texture, Vec3 center, double width, double height) {
        return new Mesh(texture, true, center, new double[]{width * 0.5D}, new double[]{height * 0.5D}, new double[]{0.0D, 1.0D});
    }

    /** A camera-facing strip along a curved path. Points are offsets from the anchor, with a width at each point. */
    public static Mesh ribbon(Id texture, Vec3 anchor, Vec3[] points, double[] widths) {
        if (points.length < 2 || points.length != widths.length) {
            throw new IllegalArgumentException("A ribbon needs at least two points and a width at each point");
        }
        Mesh mesh = new Mesh(texture, false, anchor, widths.clone(), new double[0], new double[0]);
        mesh.ribbon = points.clone();
        return mesh;
    }

    /** One articulated part, in local coordinates about the cue anchor. */
    public static Mesh piece(Vec3 anchor, FxPiece piece, Transform pose) {
        return solidPart(anchor, Objects.requireNonNull(piece).cuts(), pose);
    }

    private static final List<FxPiece.Cut> BOX = List.of(new FxPiece.Cut(Vec3.ZERO, new Vec3(16, 16, 16)));

    public static Mesh box(Vec3 anchor, Transform pose) {
        return solidPart(anchor, BOX, pose);
    }

    private static Mesh solidPart(Vec3 anchor, List<FxPiece.Cut> cuts, Transform pose) {
        Vec3 size = pose.scale();
        Mesh mesh = new Mesh(CHISEL, false, anchor.add(pose.translation()), new double[]{size.x(), size.y(), size.z()},
                new double[0], new double[0]);
        mesh.cuts = cuts;
        mesh.rotation = pose.leftRotation();
        return mesh;
    }

    /** Shows {@code mesh} under {@code key} for this tick. */
    public static void show(Object key, Mesh mesh) {
        Entry entry = ENTRIES.computeIfAbsent(key, (Object ignored) -> new Entry());
        long now = clock;
        synchronized (entry) {
            if (entry.shown != now) {
                entry.previous = entry.shown == now - 1L ? entry.current : null;
                entry.shown = now;
            }
            // A cue can replace its slot twice in one tick, even with a different mesh type.
            if (entry.previous != null && !comparable(entry.previous, mesh)) {
                entry.previous = null;
            }
            entry.current = mesh;
        }
    }

    /** Whether something showed a surface under {@code key} during this tick. */
    public static boolean showing(Object key) {
        Entry entry = ENTRIES.get(key);
        return entry != null && entry.shown == clock;
    }

    /**
     * Plays a surface under {@code key} for {@code ticks} client ticks with no caller to show it each tick:
     * {@code frames} gives its mesh at each age from 0. Playing a key again starts it over.
     */
    public static void play(Object key, int ticks, IntFunction<Mesh> frames) {
        PLAYED.put(key, new Played(Math.max(1, ticks), frames));
        show(key, frames.apply(0));
    }

    /** Ends the tick: meshes not shown during it are gone from the next frame on. */
    public static void tick() {
        Iterator<Map.Entry<Object, Played>> played = PLAYED.entrySet().iterator();
        while (played.hasNext()) {
            Map.Entry<Object, Played> next = played.next();
            Played surface = next.getValue();
            surface.age++;
            if (surface.age >= surface.ticks) {
                played.remove();
            } else {
                show(next.getKey(), surface.frames.apply(surface.age));
            }
        }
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
        PLAYED.clear();
        ENTRIES.clear();
    }

    /** This frame's quads by texture, each batch round the centre of its first mesh; sprites and ribbons face the camera. */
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
            Builder builder = builders.computeIfAbsent(mesh.texture, (Id ignored) -> new Builder(mesh.center));
            if (mesh.cuts != null) {
                solid(builder, mesh);
            } else if (mesh.ribbon != null) {
                ribbon(builder, mesh, new Vec3(cameraX, cameraY, cameraZ));
            } else if (mesh.sprite) {
                sprite(builder, mesh, cameraX, cameraY, cameraZ);
            } else {
                lathe(builder, mesh, new Vec3(cameraX, cameraY, cameraZ));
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
        return a != null && a.sprite == b.sprite && a.cuts == b.cuts && a.texture.equals(b.texture) && a.radii.length == b.radii.length
                && (a.ribbon == null) == (b.ribbon == null) && a.segments == b.segments;
    }

    private static Mesh blend(Mesh a, Mesh b, double t) {
        Mesh mesh = new Mesh(b.texture, b.sprite, new Vec3(mix(a.center.x(), b.center.x(), t), mix(a.center.y(), b.center.y(), t),
                mix(a.center.z(), b.center.z(), t)), mix(a.radii, b.radii, t), mix(a.heights, b.heights, t), mix(a.vs, b.vs, t));
        mesh.fades = mix(a.fades, b.fades, t);
        mesh.profile = b.profile;
        mesh.cuts = b.cuts;
        if (b.cuts != null) {
            mesh.rotation = interpolate(a.rotation, b.rotation, t);
        }
        if (b.ribbon != null) {
            mesh.ribbon = new Vec3[b.ribbon.length];
            for (int i = 0; i < b.ribbon.length; i++) {
                Vec3 from = a.ribbon[i];
                mesh.ribbon[i] = from.add(b.ribbon[i].subtract(from).multiply(t));
            }
        }
        mesh.axis = b.axis;
        mesh.segments = b.segments;
        mesh.repeat = mix(a.repeat, b.repeat, t);
        mesh.u = mix(a.u, b.u, t);
        mesh.v = mix(a.v, b.v, t);
        mesh.turn = mix(a.turn, b.turn, t);
        mesh.upright = b.upright;
        mesh.rgb = b.rgb;
        mesh.alpha = mix(a.alpha, b.alpha, t);
        mesh.climb = mix(a.climb, b.climb, t);
        mesh.sweepFrom = mix(a.sweepFrom, b.sweepFrom, t);
        mesh.sweepTo = mix(a.sweepTo, b.sweepTo, t);
        mesh.fadeIn = b.fadeIn;
        mesh.fadeOut = b.fadeOut;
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

    private static final Id CHISEL = Id.adapt("textures/fx/chisel.png");
    // Corner bits select the maximum x, y and z of a cut. Wind each quad outwards.
    private static final int[][] FACES = {{2, 6, 7, 3}, {4, 0, 1, 5}, {6, 4, 5, 7}, {3, 1, 0, 2}, {2, 0, 4, 6}, {7, 5, 1, 3}};
    private static final double[] LIGHT = {1, 0.58, 0.86, 0.86, 0.72, 0.72};

    private static Quat interpolate(Quat a, Quat b, double t) {
        double end = a.x() * b.x() + a.y() * b.y() + a.z() * b.z() + a.w() * b.w() < 0 ? -t : t;
        double x = (1 - t) * a.x() + end * b.x();
        double y = (1 - t) * a.y() + end * b.y();
        double z = (1 - t) * a.z() + end * b.z();
        double w = (1 - t) * a.w() + end * b.w();
        double n = Math.sqrt(x * x + y * y + z * z + w * w);
        return new Quat((float) (x / n), (float) (y / n), (float) (z / n), (float) (w / n));
    }

    private static void solid(Builder out, Mesh mesh) {
        Vec3 x = DisplayRig.rotate(mesh.rotation, new Vec3(mesh.radii[0] / 16, 0, 0));
        Vec3 y = DisplayRig.rotate(mesh.rotation, new Vec3(0, mesh.radii[1] / 16, 0));
        Vec3 z = DisplayRig.rotate(mesh.rotation, new Vec3(0, 0, mesh.radii[2] / 16));
        int rgb = mesh.rgb;
        for (int face = 0; face < FACES.length; face++) {
            double light = LIGHT[face];
            int shaded = (color(mesh, 1) & 0xff000000) | ((int) ((rgb >> 16) * light) << 16)
                    | ((int) (((rgb >> 8) & 255) * light) << 8) | (int) ((rgb & 255) * light);
            for (FxPiece.Cut cut : mesh.cuts) {
                for (int i = 0; i < 4; i++) {
                    int corner = FACES[face][i];
                    out.vertex(mesh.center.x() - out.originX, mesh.center.y() - out.originY, mesh.center.z() - out.originZ,
                            x, y, z, ((corner & 1) == 0 ? cut.from().x() : cut.to().x()) - 8,
                            ((corner & 2) == 0 ? cut.from().y() : cut.to().y()) - 8,
                            ((corner & 4) == 0 ? cut.from().z() : cut.to().z()) - 8,
                            i < 2 ? 0 : 1, i == 0 || i == 3 ? 0 : 1, shaded);
                }
            }
        }
    }

    private static void lathe(Builder out, Mesh mesh, Vec3 camera) {
        Vec3 up = mesh.axis;
        double eye = camera.subtract(mesh.center).dot(up);
        // A flat ring has no inside, so it is wound toward the camera: the entity shader draws a back at 0.4 brightness.
        boolean flat = mesh.climb == 0.0D && Arrays.stream(mesh.heights).allMatch((double height) -> height == mesh.heights[0]);
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : unit(new Vec3(up.z(), 0.0D, -up.x()));
        Vec3 front = new Vec3(up.y() * side.z() - up.z() * side.y(), up.z() * side.x() - up.x() * side.z(),
                up.x() * side.y() - up.y() * side.x());
        double ox = mesh.center.x() - out.originX;
        double oy = mesh.center.y() - out.originY;
        double oz = mesh.center.z() - out.originZ;
        int segments = mesh.segments;
        int points = mesh.radii.length;
        double span = mesh.sweepTo - mesh.sweepFrom;
        if (Math.abs(span) <= 1.0E-4D) {
            return;
        }
        for (int segment = 0; segment < segments; segment++) {
            double gap = mesh.profile == null ? 0 : mesh.profile.gap() * 0.5D;
            double height = mesh.profile == null ? 1 : mesh.profile.height(segment);
            double share0 = (segment + gap) / segments;
            double share1 = (segment + 1 - gap) / segments;
            double a0 = mesh.turn + mesh.sweepFrom + span * share0;
            double a1 = mesh.turn + mesh.sweepFrom + span * share1;
            double f0 = along(mesh, share0);
            double f1 = along(mesh, share1);
            double u0 = mesh.u + mesh.repeat * share0;
            double u1 = mesh.u + mesh.repeat * share1;
            double lift0 = mesh.climb * share0;
            double lift1 = mesh.climb * share1;
            double c0 = Math.cos(a0);
            double s0 = Math.sin(a0);
            double c1 = Math.cos(a1);
            double s1 = Math.sin(a1);
            for (int point = 0; point + 1 < points; point++) {
                int top0 = color(mesh, mesh.fades[point] * f0);
                int bottom0 = color(mesh, mesh.fades[point + 1] * f0);
                int top1 = color(mesh, mesh.fades[point] * f1);
                int bottom1 = color(mesh, mesh.fades[point + 1] * f1);
                if (((top0 | bottom0 | top1 | bottom1) >>> 24) == 0) {
                    continue;
                }
                double rt = mesh.radii[point];
                double rb = mesh.radii[point + 1];
                double ht = mesh.heights[point] * height;
                double hb = mesh.heights[point + 1] * height;
                double vt = mesh.vs[point] + mesh.v;
                double vb = mesh.vs[point + 1] + mesh.v;
                boolean behind = flat && (rb - rt) * span * (eye - ht) < 0.0D;
                out.vertex(ox, oy, oz, side, front, up, rt * c0, rt * s0, ht + lift0, u0, vt, top0);
                if (behind) {
                    out.vertex(ox, oy, oz, side, front, up, rt * c1, rt * s1, ht + lift1, u1, vt, top1);
                } else {
                    out.vertex(ox, oy, oz, side, front, up, rb * c0, rb * s0, hb + lift0, u0, vb, bottom0);
                }
                out.vertex(ox, oy, oz, side, front, up, rb * c1, rb * s1, hb + lift1, u1, vb, bottom1);
                if (behind) {
                    out.vertex(ox, oy, oz, side, front, up, rb * c0, rb * s0, hb + lift0, u0, vb, bottom0);
                } else {
                    out.vertex(ox, oy, oz, side, front, up, rt * c1, rt * s1, ht + lift1, u1, vt, top1);
                }
            }
        }
    }

    /** Alpha at a share of the way along a sweep. */
    private static double along(Mesh mesh, double share) {
        double fade = 1.0D;
        if (mesh.fadeIn > 0.0D) {
            fade = Math.min(fade, share / mesh.fadeIn);
        }
        if (mesh.fadeOut > 0.0D) {
            fade = Math.min(fade, (1.0D - share) / mesh.fadeOut);
        }
        return fade;
    }

    private static void ribbon(Builder out, Mesh mesh, Vec3 camera) {
        Vec3 eye = camera.subtract(mesh.center);
        Vec3 origin = mesh.center.add(-out.originX, -out.originY, -out.originZ);
        Vec3[] points = mesh.ribbon;
        Vec3 last = Vec3.ZERO;
        for (int i = 0; i < points.length; i++) {
            Vec3 tangent = points[Math.min(i + 1, points.length - 1)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 side = tangent.cross(eye.subtract(points[i])).normalize();
            // Looking straight down a bend must not turn the next quad inside out.
            if (side.lengthSquared() == 0) {
                side = last;
            } else if (last.dot(side) < 0) {
                side = side.multiply(-1);
            }
            if (i > 0 && points[i - 1].distanceSquared(points[i]) > 1E-12) {
                // The entity shader draws a quad seen from behind at 0.4 brightness, so each one is wound toward the camera.
                Vec3 chord = points[i].subtract(points[i - 1]);
                int lead = chord.cross(last.add(side)).dot(eye.subtract(points[i])) > 0 ? -1 : 1;
                edge(out, mesh, origin, i - 1, last, lead);
                edge(out, mesh, origin, i, side, lead);
                edge(out, mesh, origin, i, side, -lead);
                edge(out, mesh, origin, i - 1, last, -lead);
            }
            last = side;
        }
    }

    private static void edge(Builder out, Mesh mesh, Vec3 origin, int index, Vec3 side, int sign) {
        Vec3 at = origin.add(mesh.ribbon[index]);
        out.vertex(at.x(), at.y(), at.z(), side, Vec3.ZERO, Vec3.ZERO, sign * mesh.radii[index] * 0.5, 0, 0,
                sign < 0 ? 0 : 1, (double) index / (mesh.ribbon.length - 1), color(mesh, mesh.fades[index]));
    }

    private static void sprite(Builder out, Mesh mesh, double cameraX, double cameraY, double cameraZ) {
        double cx = mesh.center.x() - cameraX;
        double cy = mesh.center.y() - cameraY;
        double cz = mesh.center.z() - cameraZ;
        double distance = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (distance < 1.0E-6D) {
            return;
        }
        double level = Math.sqrt(cx * cx + cz * cz);
        Vec3 toward = mesh.upright && level > 1.0E-6D ? new Vec3(-cx / level, 0.0D, -cz / level)
                : new Vec3(-cx / distance, -cy / distance, -cz / distance);
        double ox = mesh.center.x() - out.originX;
        double oy = mesh.center.y() - out.originY;
        double oz = mesh.center.z() - out.originZ;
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
        private final double originX;
        private final double originY;
        private final double originZ;

        Builder(Vec3 origin) {
            this.originX = origin.x();
            this.originY = origin.y();
            this.originZ = origin.z();
        }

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
            return new Batch(texture, originX, originY, originZ, Arrays.copyOf(vertices, count * STRIDE),
                    Arrays.copyOf(colors, count));
        }
    }
}
