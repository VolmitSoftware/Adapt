package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Herbalism's small solid pieces: crumbs that fall and settle, leaf cards, sap beads and the colours of eaten food. */
final class HerbalismArt {
    static final Id LEAF = Shells.texture("petal");
    static final Id FOAM = Shells.texture("foam");
    /** Blocks per tick squared a crumb falls by. */
    static final double GRAVITY = 0.04D;
    private static final double BOUNCE = 0.3D;
    private static final Rgb BREAD = Rgb.of(0xC8A060);
    private static final Rgb APPLE = Rgb.of(0xC83A2A);
    private static final Rgb CARROT = Rgb.of(0xE58A2A);
    private static final Rgb POTATO = Rgb.of(0xC9A66B);
    private static final Rgb BEETROOT = Rgb.of(0xA8323E);
    private static final Rgb BERRY = Rgb.of(0x8E1F2A);
    private static final Rgb GOLDEN = Rgb.of(0xE8C44A);
    static final Rgb GLOW_BERRY = Rgb.of(0xF5A83A);
    private static final Set<String> PLANT_FOODS = Set.of("apple", "carrot", "potato", "baked_potato", "beetroot",
            "sweet_berries", "glow_berries", "melon_slice");

    private HerbalismArt() {
    }

    /** The colour of crumbs shaken off {@code food}; root brown for anything without its own. */
    static Rgb foodTint(Id food) {
        if (food == null) {
            return SkillMaterial.HERBALISM_ROOT;
        }
        return switch (food.path()) {
            case "bread", "cookie", "pumpkin_pie" -> BREAD;
            case "apple" -> APPLE;
            case "carrot" -> CARROT;
            case "potato", "baked_potato" -> POTATO;
            case "beetroot", "beetroot_soup" -> BEETROOT;
            case "sweet_berries", "glow_berries" -> BERRY;
            case "golden_apple", "enchanted_golden_apple", "golden_carrot" -> GOLDEN;
            default -> SkillMaterial.HERBALISM_ROOT;
        };
    }

    /** Whether {@code food} grew on a plant, so a leaf comes off with its crumbs. */
    static boolean plantFood(Id food) {
        return food != null && PLANT_FOODS.contains(food.path());
    }

    /**
     * Where a piece is {@code t} ticks after leaving {@code from} at {@code velocity}: it falls under {@link #GRAVITY},
     * bounces once off {@code floor} and then rests on it. A NaN floor lets it fall forever.
     */
    static Vec3 fall(Vec3 from, Vec3 velocity, double t, double floor) {
        double land = Double.isNaN(floor) ? Double.NaN : landing(from.y() - floor, velocity.y());
        if (Double.isNaN(land) || t <= land) {
            return from.add(velocity.multiply(t)).add(0.0D, -0.5D * GRAVITY * t * t, 0.0D);
        }
        Vec3 first = from.add(velocity.x() * land, 0.0D, velocity.z() * land);
        double rebound = BOUNCE * (GRAVITY * land - velocity.y());
        double air = 2.0D * rebound / GRAVITY;
        double hop = Math.min(t - land, air);
        double y = floor + rebound * hop - 0.5D * GRAVITY * hop * hop;
        double slide = BOUNCE * hop;
        return new Vec3(first.x() + velocity.x() * slide, Math.max(floor, y), first.z() + velocity.z() * slide);
    }

    /** Ticks until a piece {@code height} above its floor, rising at {@code up}, first meets it; NaN when below it. */
    static double landing(double height, double up) {
        if (height < 0.0D) {
            return Double.NaN;
        }
        return (up + Math.sqrt(up * up + 2.0D * GRAVITY * height)) / GRAVITY;
    }

    /**
     * One crumb box {@code size} across, {@code age - start} ticks into its fall from {@code from}, faded out between
     * {@code fadeFrom} and {@code fadeTo}. Nothing before {@code start} or once faded.
     */
    static void crumb(CueKit k, int slot, Vec3 from, Vec3 velocity, double floor, double size, int tint, int start,
                      int fadeFrom, int fadeTo, double alpha) {
        if (k.age() < start) {
            return;
        }
        double fade = 1.0D - Shells.ease((k.age() - fadeFrom) / (double) Math.max(1, fadeTo - fadeFrom));
        if (fade <= 0.0D || alpha <= 0.0D) {
            return;
        }
        double t = k.age() - start;
        Vec3 at = fall(from, velocity, t, floor);
        Quat turn = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) (slot * 1.3D + t * 0.2D));
        k.mesh(slot, WorldMeshes.box(at, new Transform(new Vec3(-size * 0.5D, 0.0D, -size * 0.5D), turn,
                new Vec3(size, size, size), Quat.IDENTITY)).tint(tint).alpha(alpha * fade));
    }

    /** A leaf card {@code length} long rising from {@code base} along {@code axis}, its blade lying along {@code across}. */
    static WorldMeshes.Mesh leaf(Vec3 base, Vec3 axis, Vec3 across, double length, int tint, double alpha) {
        return WorldMeshes.card(LEAF, base, new double[]{0.004D, length * 0.34D, length * 0.3D, 0.004D},
                new double[]{length, length * 0.62D, length * 0.28D, 0.0D}).axis(axis).across(across).tint(tint).alpha(alpha);
    }

    /** A small round bead, sap or blood or water, {@code radius} across at {@code at}. */
    static WorldMeshes.Mesh bead(Vec3 at, double radius, int tint, double alpha) {
        return WorldMeshes.sphere(MeshArt.BAND, at, radius, 6, 0.0D, 1.0D).segments(8).tint(tint).alpha(alpha);
    }

    /** Level unit vector at {@code degrees} round the vertical from +x toward +z. */
    static Vec3 round(double degrees) {
        double radians = Math.toRadians(degrees);
        return new Vec3(Math.cos(radians), 0.0D, Math.sin(radians));
    }
}
