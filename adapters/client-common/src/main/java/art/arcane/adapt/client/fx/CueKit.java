package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntFunction;

/**
 * One tick of a coded cue: its age, anchor and arguments, plus shapes that give each particle its own velocity and
 * orient by vectors. Counts follow the player's particle density. Positions are absolute; {@link #at} offsets from
 * the anchor.
 */
public final class CueKit {
    private static final double EPSILON = 1.0E-9D;
    private static final double GOLDEN_ANGLE = Math.PI * (3.0D - Math.sqrt(5.0D));
    private static final Vec3 FORWARD = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Id FALLBACK = Id.minecraft("poof");

    /** Where a cue's particles and sounds go and where it reads the world; the game in play, a recorder in tests. */
    public interface Sink {
        void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz);

        void sound(Id sound, Vec3 at, float volume, float pitch);

        boolean known(Id particle);

        double density();

        /** Velocity of the entity in blocks per tick, or null when it is not on this client. */
        Vec3 motion(int entityId);

        /** Unit look vector of the entity, or null when it is not on this client. */
        Vec3 look(int entityId);

        /** Position of the entity with this uuid, or null when it is not on this client. */
        Vec3 position(UUID entity);

        /**
         * Whether this client watches the cue's actor from the actor's own eyes: the followed entity, or without one the
         * player standing where the cue was played, is this client's player and the camera is in first person.
         */
        boolean firstPersonActor(int entityId, Vec3 anchor);

        /** Whether {@code entityId} is this client's own player; false by default. */
        default boolean self(int entityId) {
            return false;
        }

        /**
         * Whether {@code particle} is a sprite laid in the world along its spawn velocity; a fallback particle is not,
         * and would fly off along it.
         */
        default boolean oriented(Id particle) {
            return particle.namespace().equals(Id.ADAPT) && known(particle);
        }

        /**
         * Keeps one looping copy of {@code sound} on the entity for another tick, easing to the volume and pitch; it fades
         * out once no cue holds it. Silent by default.
         */
        default void loop(Id sound, int entityId, Vec3 at, float volume, float pitch) {
        }

        /** {@code spec} in {@code skill}'s colour when it is a sprite that takes the skill tint; unchanged by default. */
        default ParticleSpec tinted(Id skill, ParticleSpec spec) {
            return spec;
        }

        /** Shows a world mesh under {@code key} for this tick. Nothing by default. */
        default void mesh(Object key, WorldMeshes.Mesh mesh) {
        }

        /** Plays a world mesh under {@code key} for {@code ticks} by itself. Nothing by default. */
        default void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        }
    }

    static final Sink WORLD = new Sink() {
        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            ClientFx.particle(spec, forced, x, y, z, vx, vy, vz);
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            ClientFx.sound(sound, at.x(), at.y(), at.z(), volume, pitch);
        }

        @Override
        public boolean known(Id particle) {
            return ClientFx.particleKnown(particle);
        }

        @Override
        public double density() {
            return ShapeExpander.density().scale();
        }

        @Override
        public Vec3 motion(int entityId) {
            return ClientFx.entityMotion(entityId);
        }

        @Override
        public Vec3 look(int entityId) {
            return ClientFx.entityLook(entityId);
        }

        @Override
        public Vec3 position(UUID entity) {
            return ClientFx.entityPosition(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return ClientFx.firstPersonActor(entityId, anchor);
        }

        @Override
        public boolean self(int entityId) {
            return ClientFx.self(entityId);
        }

        @Override
        public boolean oriented(Id particle) {
            SpriteDefinitions.Definition definition = SpriteDefinitions.definition(particle);
            return definition != null && SpriteDefinitions.oriented(definition.motion());
        }

        @Override
        public void loop(Id sound, int entityId, Vec3 at, float volume, float pitch) {
            LoopSounds.hold(sound, entityId, at, volume, pitch);
        }

        @Override
        public ParticleSpec tinted(Id skill, ParticleSpec spec) {
            return Palette.tinted(skill, null, spec);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    };

    /** A particle with its tint and visibility, resolved once per tick against what this client can draw. */
    public record Brush(ParticleSpec spec, boolean forced) {
        public Brush {
            Objects.requireNonNull(spec, "spec");
        }

        /** The same particle tinted: dust takes the colour as its own, a sprite or tintable particle as its tint. */
        public Brush tint(Rgb color) {
            if (color == null) {
                return this;
            }
            if (spec.type().equals(Id.minecraft("dust"))) {
                float size = spec.data() instanceof ParticleData.Dust dust ? dust.size() : 1.0F;
                return new Brush(new ParticleSpec(spec.type(), new ParticleData.Dust(color, size)), forced);
            }
            return new Brush(new ParticleSpec(spec.type(), new ParticleData.Color(color)), forced);
        }

        /** The same particle drawn at any distance and particle setting. */
        public Brush always() {
            return new Brush(spec, true);
        }
    }

    private final Sink sink;
    private final int age;
    private final int lifetime;
    private final boolean attached;
    private final Vec3 anchor;
    private final FxArgs args;
    private final int entityId;
    private final Id skill;
    private final Random random;
    private Object owner = this;
    private int flourishes;

    public CueKit(Sink sink, int age, int lifetime, boolean attached, Vec3 anchor, FxArgs args, int entityId, Id skill,
                  Random random) {
        this.sink = Objects.requireNonNull(sink, "sink");
        this.age = Math.max(0, age);
        this.lifetime = Math.max(1, lifetime);
        this.attached = attached;
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        this.args = args == null ? FxArgs.EMPTY : args;
        this.entityId = entityId;
        this.skill = skill;
        this.random = Objects.requireNonNull(random, "random");
    }

    /** The kit for {@code cue} this tick in the world, or null while it has nowhere to draw. */
    public static CueKit of(CueInstance cue, int lifetime) {
        Vec3 anchor = cue.anchor();
        if (anchor == null) {
            return null;
        }
        CueKit kit = new CueKit(WORLD, cue.age(), lifetime, cue.attached(), anchor, cue.args(), cue.entityId(), cue.skill(),
                ThreadLocalRandom.current());
        kit.owner = cue;
        return kit;
    }

    public int age() {
        return age;
    }

    public int lifetime() {
        return lifetime;
    }

    /** True for a cue that runs on its entity until the server ends it. */
    public boolean attached() {
        return attached;
    }

    /** Network id of the entity this cue follows, or -1 without one. */
    public int entityId() {
        return entityId;
    }

    /** How far through its lifetime the cue is, 0 on the first tick and 1 on the last. */
    public double progress() {
        return lifetime <= 1 ? 1.0D : Math.min(1.0D, (double) age / (lifetime - 1));
    }

    /** True on tick {@code tick} only. */
    public boolean at(int tick) {
        return age == tick;
    }

    /** True every {@code period} ticks, starting at 0. */
    public boolean every(int period) {
        return period <= 1 || age % period == 0;
    }

    /** True from tick {@code from} through tick {@code until}. */
    public boolean during(int from, int until) {
        return age >= from && age <= until;
    }

    /**
     * Strength of a sustained effect at this age: rises from 0 to 1 over {@code in} ticks, holds, then falls to 0 over the
     * last {@code out} ticks of the lifetime. An attached cue never fades out.
     */
    public double envelope(int in, int out) {
        double rise = in <= 0 ? 1.0D : Math.min(1.0D, (age + 1.0D) / in);
        if (attached || out <= 0) {
            return rise;
        }
        double fall = Math.min(1.0D, Math.max(0.0D, (double) (lifetime - age) / out));
        return Math.min(rise, fall);
    }

    public Vec3 anchor() {
        return anchor;
    }

    /** The anchor moved by an offset. */
    public Vec3 at(double dx, double dy, double dz) {
        return anchor.add(dx, dy, dz);
    }

    public FxArgs args() {
        return args;
    }

    /** The skill that owns the cue, or null. */
    public Id skill() {
        return skill;
    }

    public Random random() {
        return random;
    }

    /** A number fixed for this cue's whole life, for shapes that must hold still from tick to tick. */
    public long seed() {
        return System.identityHashCode(owner) * 0x9E3779B97F4A7C15L;
    }

    public double number(String name, double fallback) {
        return args.number(name, fallback);
    }

    public int integer(String name, int fallback) {
        return args.integer(name, fallback);
    }

    public boolean flag(String name) {
        return args.flag(name);
    }

    public Vec3 vector(String name, Vec3 fallback) {
        return args.vector(name, fallback);
    }

    public Rgb color(String name, Rgb fallback) {
        return args.color(name, fallback);
    }

    public Id id(String name, Id fallback) {
        return args.id(name, fallback);
    }

    /** Where the entity named by argument {@code name} stands now, or null when this client does not see it. */
    public Vec3 entity(String name) {
        UUID uuid = args.entity(name, null);
        return uuid == null ? null : sink.position(uuid);
    }

    /** Whether the entity this cue follows is this client's own player. */
    public boolean followsSelf() {
        return sink.self(entityId);
    }

    /**
     * Whether this viewer is the actor seeing through their own eyes. Parts drawn at the actor's hands, held item or
     * body sit in front of that camera, so a cue skips them for this viewer while everyone else still sees them.
     */
    public boolean firstPersonActor() {
        return sink.firstPersonActor(entityId, anchor);
    }

    /** Velocity of the followed entity in blocks per tick; zero without one. */
    public Vec3 motion() {
        Vec3 motion = entityId < 0 ? null : sink.motion(entityId);
        return motion == null ? Vec3.ZERO : motion;
    }

    /** Look of the followed entity, else vector argument {@code direction}, else south. */
    public Vec3 look() {
        Vec3 look = entityId < 0 ? null : sink.look(entityId);
        if (look != null && look.lengthSquared() > EPSILON) {
            return look.normalize();
        }
        Vec3 direction = args.vector("direction", null);
        return direction != null && direction.lengthSquared() > EPSILON ? direction.normalize() : FORWARD;
    }

    /**
     * Level heading of the cue: vector argument {@code direction}, else where the followed entity moves, else where it
     * looks, else south.
     */
    public Vec3 heading() {
        Vec3 direction = flat(args.vector("direction", Vec3.ZERO));
        if (direction.lengthSquared() > EPSILON) {
            return direction.normalize();
        }
        Vec3 moving = flat(motion());
        if (moving.lengthSquared() > 1.0E-4D) {
            return moving.normalize();
        }
        Vec3 looking = flat(look());
        return looking.lengthSquared() > EPSILON ? looking.normalize() : FORWARD;
    }

    /**
     * A brush for {@code particle}, drawing {@code minecraft:poof} on a client that lacks it. A sprite that takes the
     * skill tint starts in the cue skill's colour; {@link Brush#tint} replaces it.
     */
    public Brush brush(String particle) {
        return brush(Id.parseAdapt(particle), FALLBACK);
    }

    /** A brush for {@code particle}, drawing {@code fallback} on a client that lacks it. */
    public Brush brush(String particle, String fallback) {
        return brush(Id.parseAdapt(particle), Id.parseAdapt(fallback));
    }

    public Brush brush(Id particle, Id fallback) {
        Id chosen = sink.known(particle) || fallback == null ? particle : fallback;
        return new Brush(sink.tinted(skill, ParticleSpec.of(chosen)), false);
    }

    /** Crack particles of block {@code type}, or stone when the type is null. */
    public Brush block(Id type) {
        return new Brush(new ParticleSpec(Id.minecraft("block"), new ParticleData.Block(new BlockType(type == null
                ? Id.minecraft("stone") : type))), false);
    }

    /** Coloured dust of {@code size}. */
    public Brush dust(Rgb color, float size) {
        return new Brush(ParticleSpec.dust(color, size), false);
    }

    /** {@code requested} scaled by the player's particle density, at least one when anything was asked for. */
    public int count(int requested) {
        return ShapeExpander.scaled(requested, sink.density());
    }

    /** {@code requested} scaled by a 0 to 1 strength and the density; zero once the strength reaches zero. */
    public int count(int requested, double strength) {
        if (strength <= 0.0D) {
            return 0;
        }
        return count((int) Math.max(1L, Math.round(requested * Math.min(1.0D, strength))));
    }

    /** One particle, unscaled by density. */
    public void point(Brush brush, Vec3 at, Vec3 velocity) {
        sink.particle(brush.spec(), brush.forced(), at.x(), at.y(), at.z(), velocity.x(), velocity.y(), velocity.z());
    }

    /** Particles around {@code center} with a gaussian {@code spread} and random velocities of about {@code speed}. */
    public void scatter(Brush brush, Vec3 center, int count, double spread, double speed) {
        int total = count(count);
        for (int k = 0; k < total; k++) {
            point(brush, center.add(gauss(spread), gauss(spread), gauss(spread)), new Vec3(gauss(speed), gauss(speed), gauss(speed)));
        }
    }

    /** A level ring; each particle moves out from the centre at {@code outward} and up at {@code up}. */
    public void ring(Brush brush, Vec3 center, double radius, int points, double outward, double up) {
        disc(brush, center, Vec3.UP, radius, points, outward, up);
    }

    /**
     * A ring in the plane facing {@code normal}; each particle moves out at {@code outward} and along the normal at
     * {@code along}.
     */
    public void disc(Brush brush, Vec3 center, Vec3 normal, double radius, int points, double outward, double along) {
        Vec3 axis = unit(normal, Vec3.UP);
        Vec3 first = side(axis);
        Vec3 second = axis.cross(first).normalize();
        int total = count(points);
        double phase = random.nextDouble() * Math.PI * 2.0D / Math.max(1, total);
        for (int k = 0; k < total; k++) {
            double angle = phase + Math.PI * 2.0D * k / total;
            Vec3 spoke = first.multiply(Math.cos(angle)).add(second.multiply(Math.sin(angle)));
            point(brush, center.add(spoke.multiply(radius)), spoke.multiply(outward).add(axis.multiply(along)));
        }
    }

    /**
     * A level arc of {@code span} degrees centred on {@code facing}; each particle moves out at {@code outward} and up
     * at {@code up}.
     */
    public void arc(Brush brush, Vec3 center, Vec3 facing, double radius, double span, int points, double outward, double up) {
        Vec3 forward = unit(flat(facing), FORWARD);
        double base = Math.atan2(forward.z(), forward.x());
        double width = Math.toRadians(span);
        int total = count(points);
        for (int k = 0; k < total; k++) {
            double fraction = total == 1 ? 0.5D : (double) k / (total - 1);
            double angle = base - width / 2.0D + width * fraction;
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            point(brush, center.add(spoke.multiply(radius)), spoke.multiply(outward).add(0.0D, up, 0.0D));
        }
    }

    /** A spray from {@code origin} within {@code halfAngle} degrees of {@code direction}, speeds between the bounds. */
    public void cone(Brush brush, Vec3 origin, Vec3 direction, double halfAngle, int count, double minSpeed, double maxSpeed) {
        Vec3 axis = unit(direction, Vec3.UP);
        Vec3 first = side(axis);
        Vec3 second = axis.cross(first).normalize();
        double limit = Math.toRadians(Math.max(0.0D, Math.min(180.0D, halfAngle)));
        int total = count(count);
        for (int k = 0; k < total; k++) {
            double cosine = 1.0D - random.nextDouble() * (1.0D - Math.cos(limit));
            double sine = Math.sqrt(Math.max(0.0D, 1.0D - cosine * cosine));
            double turn = random.nextDouble() * Math.PI * 2.0D;
            Vec3 heading = axis.multiply(cosine).add(first.multiply(sine * Math.cos(turn))).add(second.multiply(sine * Math.sin(turn)));
            double speed = minSpeed + random.nextDouble() * Math.max(0.0D, maxSpeed - minSpeed);
            point(brush, origin, heading.multiply(speed));
        }
    }

    /** Evenly spaced particles from {@code from} to {@code to}, all moving at {@code velocity}. */
    public void line(Brush brush, Vec3 from, Vec3 to, int points, Vec3 velocity) {
        int total = count(points);
        Vec3 span = to.subtract(from);
        for (int k = 0; k < total; k++) {
            double t = total == 1 ? 0.5D : (double) k / (total - 1);
            point(brush, from.add(span.multiply(t)), velocity);
        }
    }

    /**
     * A spiral of {@code turns} around {@code axis} from {@code base}, {@code length} long; each particle drifts along
     * the axis at {@code drift} and outward at {@code outward}.
     */
    public void spiral(Brush brush, Vec3 base, Vec3 axis, double radius, double length, double turns, int points,
                       double phaseDegrees, double drift, double outward) {
        Vec3 along = unit(axis, Vec3.UP);
        Vec3 first = side(along);
        Vec3 second = along.cross(first).normalize();
        double phase = Math.toRadians(phaseDegrees);
        int total = count(points);
        for (int k = 0; k < total; k++) {
            double t = total == 1 ? 0.5D : (double) k / (total - 1);
            double angle = phase + Math.PI * 2.0D * turns * t;
            Vec3 spoke = first.multiply(Math.cos(angle)).add(second.multiply(Math.sin(angle)));
            point(brush, base.add(along.multiply(length * t)).add(spoke.multiply(radius)),
                    spoke.multiply(outward).add(along.multiply(drift)));
        }
    }

    /** An even sphere shell, or the upper half with {@code dome}; each particle moves out at {@code outward}. */
    public void sphere(Brush brush, Vec3 center, double radius, int points, double outward, boolean dome) {
        int total = count(points);
        for (int k = 0; k < total; k++) {
            double vertical = dome ? (total == 1 ? 1.0D : (double) k / (total - 1)) : 1.0D - 2.0D * (k + 0.5D) / total;
            double across = Math.sqrt(Math.max(0.0D, 1.0D - vertical * vertical));
            double angle = GOLDEN_ANGLE * k;
            Vec3 spoke = new Vec3(Math.cos(angle) * across, vertical, Math.sin(angle) * across);
            point(brush, center.add(spoke.multiply(radius)), spoke.multiply(outward));
        }
    }

    /** Whether {@code brush} draws a sprite this client lays in the world, not a fallback particle. */
    public boolean oriented(Brush brush) {
        return sink.oriented(brush.spec().type());
    }

    /**
     * One flat sprite lying at {@code at} in the plane that faces {@code normal}, for a brush whose particle has the
     * {@code flat} motion. A fallback particle is drawn at rest instead.
     */
    public void lay(Brush brush, Vec3 at, Vec3 normal) {
        point(brush, at, oriented(brush) ? unit(normal, Vec3.UP) : Vec3.ZERO);
    }

    /**
     * One streak sprite centred on {@code at} with its length along {@code along}, for a brush whose particle has the
     * {@code streak} motion. A fallback particle is drawn at rest instead.
     */
    public void streak(Brush brush, Vec3 at, Vec3 along) {
        point(brush, at, oriented(brush) ? unit(along, FORWARD) : Vec3.ZERO);
    }

    /** Shows {@code mesh} this tick as this cue's surface number {@code slot}; shown every tick it moves smoothly. */
    public void mesh(int slot, WorldMeshes.Mesh mesh) {
        keyed(new MeshKey(owner, slot), mesh);
    }

    /** Shows {@code mesh} this tick under {@code key}, for a cue sent again each tick whose surface should still move smoothly. */
    public void keyed(Object key, WorldMeshes.Mesh mesh) {
        sink.mesh(key, mesh);
        if (owner instanceof CueInstance cue) {
            cue.drawn(key, mesh);
        }
    }

    /**
     * Plays a surface for {@code ticks} from now, outliving this tick's call: {@code frames} gives its mesh at each
     * age. A one-tick cue uses it for a flourish that lasts; called again on a later tick it starts over.
     */
    public void flourish(int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        flourishes++;
        sink.play(new MeshKey(owner, -flourishes), ticks, frames);
    }

    private record MeshKey(Object owner, int slot) {
        @Override
        public boolean equals(Object other) {
            return other instanceof MeshKey key && key.owner == owner && key.slot == slot;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(owner) * 31 + slot;
        }
    }

    /** Plays {@code sound} at the anchor. */
    public void sound(String sound, double volume, double pitch) {
        sound(Id.parseAdapt(sound), anchor, volume, pitch);
    }

    public void sound(Id sound, Vec3 at, double volume, double pitch) {
        sink.sound(sound, at, (float) volume, (float) pitch);
    }

    /**
     * Holds a looping {@code sound} on the cue's entity for this tick. Call it every tick the sound should last: it fades
     * in to the volume, follows changes of volume and pitch, and fades out when the calls stop. One copy plays per
     * entity and sound, so a cue that takes over from another on the same entity carries the loop on.
     */
    public void loop(String sound, double volume, double pitch) {
        sink.loop(Id.parseAdapt(sound), entityId, anchor, (float) volume, (float) pitch);
    }

    /** {@code vector} with its height dropped. */
    public static Vec3 flat(Vec3 vector) {
        return new Vec3(vector.x(), 0.0D, vector.z());
    }

    /** A unit vector square to {@code direction}, level when the direction is not vertical. */
    public static Vec3 side(Vec3 direction) {
        Vec3 axis = unit(direction, Vec3.UP);
        Vec3 level = new Vec3(-axis.z(), 0.0D, axis.x());
        if (level.lengthSquared() > 1.0E-6D) {
            return level.normalize();
        }
        return new Vec3(1.0D, 0.0D, 0.0D);
    }

    /** {@code vector} turned by {@code degrees} about the vertical, counter-clockwise seen from above. */
    public static Vec3 turn(Vec3 vector, double degrees) {
        double radians = Math.toRadians(degrees);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return new Vec3(vector.x() * cos - vector.z() * sin, vector.y(), vector.x() * sin + vector.z() * cos);
    }

    /** A random gaussian of standard deviation {@code size}. */
    public double gauss(double size) {
        return size == 0.0D ? 0.0D : random.nextGaussian() * size;
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector == null || vector.lengthSquared() < EPSILON ? fallback : vector.normalize();
    }

    /** A block state that only names its block, enough for crack particles. */
    private record BlockType(Id type) implements BlockStateRef {
        @Override
        public boolean isAir() {
            return false;
        }

        @Override
        public boolean isSolid() {
            return true;
        }

        @Override
        public String property(String name) {
            return null;
        }

        @Override
        public Map<String, String> properties() {
            return Collections.emptyMap();
        }

        @Override
        public BlockStateRef with(String name, String value) {
            return this;
        }

        @Override
        public int age() {
            return -1;
        }

        @Override
        public int maxAge() {
            return -1;
        }

        @Override
        public Id placementItem() {
            return type;
        }

        @Override
        public Id breakSound() {
            return Id.minecraft("block.stone.break");
        }

        @Override
        public boolean isPreferredTool(ItemRef tool) {
            return true;
        }

        @Override
        public boolean isCorrectTool(ItemRef tool) {
            return true;
        }

        @Override
        public String asString() {
            return type.toString();
        }

        @Override
        public Object unwrap() {
            return type;
        }
    }
}
