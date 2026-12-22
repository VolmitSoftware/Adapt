package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** A few drops of brew. Offsets are in blocks from the stand stem or the splash impact. */
final class BrewDrops {
    /** Blocks a falling drop gains in downward speed each tick. */
    static final double GRAVITY = 0.04D;

    private BrewDrops() {
    }

    /**
     * A bead of {@code colour} thrown from {@code from} at {@code velocity} on tick {@code start}. It falls to
     * {@code floorY}, lies there as a splat of {@code splat} and dries away over {@code dry} ticks.
     */
    static void fling(CueKit k, int slot, int colour, Vec3 from, Vec3 velocity, double radius, double splat, int start,
                      double floorY, int dry, double alpha) {
        int t = k.age() - start;
        if (t < 0 || alpha <= 0.0D) {
            return;
        }
        double drop = from.y() - floorY;
        double reach = velocity.y() * velocity.y() + 2.0D * GRAVITY * drop;
        double land = reach < 0.0D ? 0.0D : (velocity.y() + Math.sqrt(reach)) / GRAVITY;
        if (t < land) {
            Vec3 at = from.add(velocity.x() * t, velocity.y() * t - 0.5D * GRAVITY * t * t, velocity.z() * t);
            k.mesh(slot, WorldMeshes.sphere(MeshArt.BAND, at, radius, 6, 0.0D, 1.0D).segments(8).tint(colour).alpha(alpha));
            return;
        }
        double share = (t - land) / Math.max(1, dry);
        if (share >= 1.0D) {
            return;
        }
        Vec3 rest = new Vec3(from.x() + velocity.x() * land, floorY + 0.02D, from.z() + velocity.z() * land);
        k.mesh(slot, WorldMeshes.disc(GearMeshes.SPLAT, rest, 0.0D, splat * (1.0D - 0.4D * share)).segments(16)
                .turn(GearMeshes.lay(rest)).tint(colour).alpha(alpha * (1.0D - share)));
    }

    /** The height of the ground under {@code point}, or a block below it when none is in reach. */
    static double floorY(CueKit k, Vec3 point) {
        Vec3 ground = k.groundAt(point);
        return ground == null ? point.y() - 1.0D : ground.y();
    }

    /**
     * The level unit vector toward one hand, square to {@link CueKit#heading()}: which side a hand is on comes from the
     * player's arms, the way it points from the sent body direction, so moving backward does not swap it.
     */
    static Vec3 hand(CueKit k, boolean main) {
        Vec3 right = CueKit.side(k.heading());
        boolean rightHand = k.handSide(main).dot(CueKit.side(CueKit.flat(k.look()))) >= 0.0D;
        return rightHand ? right : right.multiply(-1.0D);
    }

    /** {@code from} moved {@code share} of the way to {@code to}, channel by channel. */
    static int mix(Rgb from, Rgb to, double share) {
        double keep = 1.0D - share;
        int red = (int) Math.round(from.red() * keep + to.red() * share);
        int green = (int) Math.round(from.green() * keep + to.green() * share);
        int blue = (int) Math.round(from.blue() * keep + to.blue() * share);
        return (red << 16) | (green << 8) | blue;
    }

    /** A tapered tail ending in a heavy bead. Both ends can move as the liquid stretches. */
    private static void drop(CueKit k, int slot, int colour, Vec3 top, Vec3 tip, double width, double opacity) {
        Vec3 delta = tip.subtract(top);
        if (opacity <= 0 || delta.lengthSquared() < 1.0E-7) {
            return;
        }
        Vec3[] points = {top, top.add(delta.multiply(0.5)), top.add(delta.multiply(0.81)), tip};
        double[] widths = {0.001, width * 0.33, width, 0.001};
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths).tint(colour).alpha(opacity));
    }

    /** Drops stop mid-splash, quiver there, then fall back onto the same spot on the server's echo. */
    static void echo(CueKit k) {
        int delay = Math.max(1, k.integer("delay", 40));
        double reach = Math.min(1.6, Math.max(0.5, k.number("radius", 4) * 0.36));
        boolean falling = k.flag("echo");
        int since = k.age() - delay;
        if (k.at(0) || (falling && since == 0)) {
            k.sound("minecraft:block.bell.resonate", 0.22, falling ? 1.4 : 1.8);
        }
        if (falling && since == 6) {
            k.sound("minecraft:entity.splash_potion.break", 0.3, 1.6);
        }
        double lift = Math.min(1, (k.age() + 1.0) / Math.min(9, delay));
        double fall = falling ? Math.pow(Math.max(0, Math.min(1, (since + 1.0) / 8)), 2) : 0;
        double span = (2 - lift) * lift * (1 - fall);
        double bob = 0.035 * Math.sin(k.age() * 0.43);
        bead(k, 0, new Vec3(-reach, 0.47 + bob, -0.11), span, falling);
        bead(k, 1, new Vec3(reach * 0.36, 0.95 - bob, 0.26), span, falling);
        bead(k, 2, new Vec3(0.15, 0.33 + bob, -reach * 0.68), span, falling);
    }

    private static void bead(CueKit k, int slot, Vec3 offset, double span, boolean falling) {
        Vec3 at = offset.multiply(span).add(0, 0.08, 0);
        Vec3 tail = falling ? offset.multiply(0.24) : new Vec3(0, 0.19, 0);
        drop(k, slot, falling ? 0xFFD783 : 0xC9ACF7, at.add(tail), at, 0.061, 0.86 * Math.min(1, span * 4));
    }

    /** Witch's Shelf throws a long tongue of liquid and two much shorter splashes over the impact. */
    static void shelf(CueKit k) {
        double radius = Math.max(0.5, k.number("radius", 2));
        int tint = k.color("color", Rgb.of(0x8A4FA0)).packed();
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.6, 0.8);
        }
        splash(k, 0, tint, new Vec3(-0.83, 0.54, 0.28), radius, 0, 10);
        splash(k, 1, tint, new Vec3(0.29, 0.83, 0.12), radius, 1, 10);
        splash(k, 2, tint, new Vec3(0.11, 0.29, -0.48), radius, 0, 6);
    }

    /**
     * One splash tongue of {@code colour} in surface {@code slot}: it leaves the anchor along {@code shape} (x and z
     * scaled by {@code radius}, y the height of its arc) from tick {@code start} and is gone {@code ticks} later.
     */
    static void splash(CueKit k, int slot, int colour, Vec3 shape, double radius, int start, int ticks) {
        double t = (k.age() - start + 0.5) / ticks;
        if (t < 0 || t >= 1) {
            return;
        }
        Vec3[] path = new Vec3[9];
        double[] widths = new double[path.length];
        for (int i = 0; i < path.length; i++) {
            double u = i / 8.0;
            double time = t - Math.min(t, 0.37) * (1 - u);
            double x = shape.x() * time + 0.16 * time * (1 - time);
            path[i] = new Vec3(x * radius, 0.06 + shape.y() * 4 * time * (1 - time), shape.z() * time * radius);
            widths[i] = 0.001 + 0.45 * u * u * (1 - u);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, widths)
                .tint(colour).alpha(0.79 * Math.min(1, (1 - t) * 4)));
    }

    /** Heavy liquor clings to the stem before stretching and slipping down the outside of the bottle. */
    static void fatigue(CueKit k) {
        double t = (k.age() + 1.0) / 9;
        drop(k, 0, 0xA69574, new Vec3(0.06, 0.27 - 0.12 * t, 0.09),
                new Vec3(0.25, 0.19 - 0.6 * t * t, 0.14), 0.035 + 0.027 * t, 0.87 * Math.min(1, (1 - t) * 5));
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5, 0.6);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.slime.squish_small", 0.4, 0.6);
        }
    }

    /** Two unequal, wobbling drops nearly collide, miss, then swap sides above the neck. */
    static void nausea(CueKit k) {
        double t = (k.age() + 1.0) / 13;
        double x = 0.28 * Math.cos(t * 6.2) - 0.09 * t;
        double y = 0.49 * t + 0.08 * Math.sin(13 * t);
        double alpha = 0.83 * Math.min(1, (1 - t) * 4);
        drop(k, 0, 0xB3C46A, new Vec3(x * 0.65, y - 0.17, 0.08), new Vec3(x, y, 0.12), 0.044, alpha);
        drop(k, 1, 0xAB75BF, new Vec3(-x * 0.72, y + 0.23, -0.07), new Vec3(-x, y + 0.13, -0.11), 0.032, alpha);
        if (k.at(0)) {
            k.sound("minecraft:entity.witch.ambient", 0.35, 1.3);
        }
    }

    /** Pet Tonic shakes off two drops at fur height. */
    static void pet(CueKit k) {
        splash(k, 0, 0x97E5DC, new Vec3(-0.49, 0.61, -0.11), 1, 0, 7);
        splash(k, 1, 0xF5E2A2, new Vec3(0.37, 0.47, 0.14), 1, 2, 6);
        if (k.at(2)) {
            k.sound("minecraft:entity.fishing_bobber.splash", 0.11, 1.85);
        }
    }

    /** The drink draws the two fists in. Knuckle Tonic's impact sparks belong to the hit instead. */
    static void grip(CueKit k) {
        double t = Math.pow((k.age() + 1.0) / 7, 2);
        for (int sign : new int[]{-1, 1}) {
            Vec3 fist = CueKit.side(k.heading()).multiply(sign * (0.61 - 0.28 * t))
                    .add(k.heading().multiply(0.35 * t)).add(0, 0.74 + 0.37 * t, 0);
            drop(k, sign + 1, 0xE8B686, fist.subtract(k.heading().multiply(0.25)).add(0, -0.14, 0),
                    fist, 0.062, 0.76 * (1 - t));
        }
        if (k.at(5)) {
            k.sound("minecraft:item.armor.equip_iron", 0.24, 0.82);
        }
    }

    /** A single bead goes back up into the chest, briefly swelling as it reaches the heart. */
    static void vintage(CueKit k) {
        double t = (k.age() + 1.0) / 9;
        Vec3 tip = new Vec3(-0.34 + 0.21 * t, 0.57 + 0.77 * (2 - t) * t, 0.26);
        drop(k, 0, 0xBF244D, tip.add(-0.12, -0.24 + 0.15 * t, 0), tip,
                0.031 + 0.065 * Math.exp(-100 * (t - 0.74) * (t - 0.74)), 0.92 * Math.min(1, 5 * (1 - t)));
    }
}
