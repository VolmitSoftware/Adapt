package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Trag'Oul's shapes: blood drops that fall and pool, cards laid on a face, tapered threads and the thorn geometry. */
final class TragOulArt {
    static final int BLOOD = SkillMaterial.TRAGOUL_BLOOD.packed();
    static final int IVORY = SkillMaterial.TRAGOUL_IVORY.packed();
    static final int DARK_BLOOD = 0x4A0A10;
    static final int POISON = 0x5A821E;
    static final int WITHER = 0x2A2236;
    static final Id SOLID = MeshArt.BAND;
    static final Id SPLAT = Shells.texture("gear_splat");
    static final Id ROOTS = Shells.texture("roots");
    static final Id GLYPH = Shells.texture("glyph");
    static final Id TEETH = Shells.texture("teeth");
    static final Id STAR = Shells.texture("star");
    static final Id STREAK = Shells.texture("streak");
    static final int LEATHER = SkillMaterial.AGILITY_LEATHER.packed();
    static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    static final Id BONE_BLOCK = Id.minecraft("bone_block");
    static final double DROP = 0.04D;
    static final double POOL = 0.1D;
    /** How far a thorn root sits out from the defender's chest toward the attacker. */
    static final double THORN_ROOT = 0.45D;
    /** How far short of the attacker's body point each thorn tip stops, inside the body. */
    static final double THORN_SINK = 0.2D;
    static final double THORN_MIN = 0.4D;
    static final double THORN_MAX = 2.6D;
    /** Beyond this gap a thorn keeps a fixed length; the drops still play at the attacker's body. */
    static final double THORN_REACH = 3.5D;
    static final double THORN_FAR = 0.9D;
    private static final double GRAVITY = 0.08D;
    private static final double BOUNCE = 0.3D;
    private static final double GROUNDED = 0.01D;
    private static final double[] THORN_TURNS = {-10.0D, 0.0D, 10.0D};

    private TragOulArt() {
    }

    /** Ticks a drop takes to fall {@code height}. */
    static int dropLands(double height) {
        return (int) Math.ceil(Math.sqrt(2.0D * Math.max(0.0D, height) / GRAVITY));
    }

    /**
     * One blood drop leaving {@code from} on tick {@code start}, falling to {@code floor}, then a pool of {@code pool}
     * radius that shrinks away by tick {@code gone}.
     */
    static void drop(CueKit k, int slot, Vec3 from, double floor, int start, int gone, double pool, int tint) {
        int age = k.age() - start;
        if (age < 0 || k.age() >= gone) {
            return;
        }
        int fall = dropLands(from.y() - floor);
        if (age < fall) {
            double y = from.y() - 0.5D * GRAVITY * age * age;
            k.mesh(slot, WorldMeshes.sphere(SOLID, from.withY(Math.max(floor + DROP, y)), DROP, 4, 0.0D, 1.0D).segments(6)
                    .tint(tint));
            return;
        }
        double left = Math.max(1, gone - start - fall);
        double shrink = 1.0D - (age - fall) / left;
        double radius = pool * Math.max(0.0D, Math.min(1.0D, shrink));
        if (radius > 0.002D) {
            k.mesh(slot, WorldMeshes.disc(SOLID, from.withY(floor), 0.0D, radius).tint(tint).alpha(0.9D));
        }
    }

    /**
     * A card laid on the plane through {@code center} with {@code normal}, {@code length} along {@code along} and
     * {@code halfWidth} either side of it.
     */
    static WorldMeshes.Mesh laid(Id texture, Vec3 center, Vec3 normal, Vec3 along, double length, double halfWidth) {
        Vec3 n = unit(normal, Vec3.UP);
        Vec3 inPlane = along.subtract(n.multiply(along.dot(n)));
        Vec3 axis = unit(inPlane, CueKit.side(n));
        Vec3 across = n.cross(axis);
        return WorldMeshes.card(texture, center, new double[]{halfWidth, halfWidth}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(axis).across(across);
    }

    /** A card lying flat on the floor, turned {@code yaw} radians. */
    static WorldMeshes.Mesh floorCard(Id texture, Vec3 center, double yaw, double length, double halfWidth) {
        return laid(texture, center, Vec3.UP, new Vec3(Math.cos(yaw), 0.0D, Math.sin(yaw)), length, halfWidth);
    }

    /**
     * A tapered thread from {@code from} to {@code to}: drawn between shares {@code tail} and {@code head} of the way,
     * bowed sideways by {@code kick} at its middle, {@code width} thick at the root thinning to the tip.
     */
    static void link(CueKit k, int slot, Vec3 from, Vec3 to, double head, double tail, double kick, double width, int tint,
                     double alpha) {
        double front = clamp(head);
        double back = clamp(tail);
        if (front - back < 0.02D || alpha <= 0.0D) {
            return;
        }
        Vec3 span = to.subtract(from);
        Vec3 side = CueKit.side(span);
        int knots = 10;
        Vec3[] points = new Vec3[knots];
        double[] widths = new double[knots];
        for (int i = 0; i < knots; i++) {
            double share = back + (front - back) * i / (knots - 1.0D);
            double bow = Math.sin(share * Math.PI) * kick;
            points[i] = from.add(span.multiply(share)).add(side.multiply(bow)).subtract(k.anchor());
            widths[i] = Math.max(0.004D, width * (1.0D - share * 0.85D));
        }
        k.mesh(slot, WorldMeshes.ribbon(SOLID, k.anchor(), points, widths).tint(tint).alpha(alpha));
    }

    /** Where a thorn's root sits for a defender's chest and an attacker's body point. */
    static Vec3 thornRoot(Vec3 chest, Vec3 body) {
        return chest.add(unit(body.subtract(chest), Vec3.UP).multiply(THORN_ROOT));
    }

    /**
     * The three thorn tips: each ends {@link #THORN_SINK} short of {@code body}, turned -10, 0 and +10 degrees about
     * the vertical round the root, the middle one raised 0.08. Thorns and Stone Thorns share these points.
     */
    static Vec3[] thornTips(Vec3 chest, Vec3 body) {
        Vec3 u = unit(body.subtract(chest), Vec3.UP);
        Vec3 root = thornRoot(chest, body);
        Vec3 aim = body.subtract(u.multiply(THORN_SINK)).subtract(root);
        double gap = body.subtract(chest).length();
        Vec3[] tips = new Vec3[THORN_TURNS.length];
        for (int i = 0; i < THORN_TURNS.length; i++) {
            Vec3 turned = CueKit.turn(aim, THORN_TURNS[i]);
            double length = gap > THORN_REACH ? THORN_FAR : Math.max(THORN_MIN, Math.min(THORN_MAX, turned.length()));
            Vec3 tip = root.add(unit(turned, u).multiply(length));
            tips[i] = THORN_TURNS[i] == 0.0D ? tip.add(0.0D, 0.08D, 0.0D) : tip;
        }
        return tips;
    }

    static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector.lengthSquared() < 1.0E-8D ? fallback : vector.normalize();
    }

    static double clamp(double share) {
        return Math.max(0.0D, Math.min(1.0D, share));
    }

    /** A small stable hash of an integer, 0 to 1. */
    static double hash(long seed) {
        long mixed = seed * 0x9E3779B97F4A7C15L;
        mixed ^= mixed >>> 31;
        mixed *= 0xBF58476D1CE4E5B9L;
        mixed ^= mixed >>> 29;
        return (mixed >>> 11) * 0x1.0p-53;
    }
    /** The level look of Minecraft yaw {@code degrees}. */
    static Vec3 yawLook(double degrees) {
        double radians = Math.toRadians(degrees);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    /** 1 up to {@code from}, falling linearly to 0 at {@code to}. */
    static double fade(int age, int from, int to) {
        if (age <= from) {
            return 1.0D;
        }
        return Math.max(0.0D, 1.0D - (double) (age - from) / Math.max(1, to - from));
    }

    /** A leather scuff laid on the floor under {@code at}, {@code length} along {@code along}. */
    static void scuff(CueKit k, int slot, Vec3 at, Vec3 along, double length, double width, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 floor = k.groundAt(at);
        k.mesh(slot, laid(SOLID, floor == null ? at : floor, Vec3.UP, CueKit.flat(along), length, width * 0.5D).tint(LEATHER)
                .alpha(alpha));
    }

    /**
     * {@code count} pieces thrown from {@code at} within {@code spread} degrees of {@code normal} (level and round when
     * null) on tick {@code start}; they fall, bounce once, lie flat on the anchor's floor and fade over ticks
     * {@code fadeFrom} to {@code goneAt}. Slots {@code slot} onward.
     */
    static void pieces(CueKit k, int slot, Vec3 at, @Nullable Vec3 normal, int count, FxPiece piece, Vec3 scale, int colour,
                       double speed, double lift, double spread, int start, int fadeFrom, int goneAt, double strength) {
        int age = k.age() - start;
        if (count <= 0 || age < 0 || k.age() >= goneAt || strength <= 0.0D) {
            return;
        }
        double floor = k.ground().y();
        TradeArt.Chips spec = TradeArt.Chips.thrown(count, speed).spread(spread).rise(lift).floor(floor).bounce(BOUNCE);
        List<TradeArt.Chip> flown = TradeArt.flight(spec, at, normal, age, goneAt - start + 1);
        double alpha = strength * fade(k.age(), fadeFrom, goneAt);
        for (int index = 0; index < flown.size(); index++) {
            TradeArt.Chip chip = flown.get(index);
            Quat turn = chip.at().y() <= floor + GROUNDED ? lying(chip.spin()) : Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) chip.spin());
            k.mesh(slot + index, WorldMeshes.piece(chip.at(), piece, new Transform(Vec3.ZERO, turn, scale, Quat.IDENTITY))
                    .tint(colour).alpha(alpha));
        }
    }

    /** A piece on the ground lies flat, its thin side up, turned {@code yaw} about the vertical. */
    private static Quat lying(double yaw) {
        double half = yaw / 2.0D;
        double tilt = Math.PI / 4.0D;
        return new Quat((float) (Math.cos(half) * Math.sin(tilt)), (float) (Math.sin(half) * Math.cos(tilt)),
                (float) (-Math.sin(half) * Math.sin(tilt)), (float) (Math.cos(half) * Math.cos(tilt)));
    }
}
