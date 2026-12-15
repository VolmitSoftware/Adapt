package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** A few drops of brew. Offsets are in blocks from the stand stem or the splash impact. */
final class BrewDrops {
    private BrewDrops() {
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

    private static void splash(CueKit k, int slot, int colour, Vec3 shape, double radius, int start, int ticks) {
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

    /** A tonic drains into a golem's joints, then seeps back out through its shoulders. */
    static void golem(CueKit k) {
        double t = (k.age() + 1.0) / 10;
        double split = Math.max(0, t - 0.38);
        Vec3 joint = new Vec3(0.07, 0.55 - 1.24 * Math.min(t, 0.38), 0.31);
        if (t < 0.5) {
            drop(k, 0, 0xCBFF99, new Vec3(-0.11, 0.56, 0.26), joint, 0.058, 0.9);
        } else {
            drop(k, 1, 0x86D26D, joint, joint.add(split, -split * split, 0), 0.067, 1 - split);
            drop(k, 2, 0xD7EC78, joint, joint.add(-1.24 * split, -split * 0.33, 0.08), 0.038, 1 - split);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.copper_bulb.turn_on", 0.22, 1.6);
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

    /** A scent catches on the shoulder and drifts backwards in two small bends. */
    static void scent(CueKit k) {
        double t = (k.age() + 1.0) / 11;
        Vec3 tip = new Vec3(0.36 + 0.13 * Math.sin(t * 8), 1.13 + 0.29 * t, -0.6 * t);
        drop(k, 0, 0xD8C47A, tip.add(-0.09 * Math.cos(t * 8), -0.11, 0.24), tip, 0.032, 0.78 * (1 - t));
    }

    /** A single bead goes back up into the chest, briefly swelling as it reaches the heart. */
    static void vintage(CueKit k) {
        double t = (k.age() + 1.0) / 9;
        Vec3 tip = new Vec3(-0.34 + 0.21 * t, 0.57 + 0.77 * (2 - t) * t, 0.26);
        drop(k, 0, 0xBF244D, tip.add(-0.12, -0.24 + 0.15 * t, 0), tip,
                0.031 + 0.065 * Math.exp(-100 * (t - 0.74) * (t - 0.74)), 0.92 * Math.min(1, 5 * (1 - t)));
    }

    /** Two short tugs pin opposite ankles to the ground. */
    static void hobble(CueKit k) {
        double t = Math.min(1, (k.age() + 1) / 7.0);
        double fade = Math.min(1, (10 - k.age()) / 4.0);
        drop(k, 0, 0x9478B0, new Vec3(-0.48, 0.03, 0.19),
                new Vec3(-0.13, 0.56 - 0.38 * t * t, 0.18), 0.043, fade);
        drop(k, 1, 0x7F879E, new Vec3(0.39, 0.04, -0.11),
                new Vec3(0.11, 0.62 - 0.51 * t, -0.19), 0.064, fade);
        if (k.at(0) || k.at(6)) {
            k.sound(k.at(0) ? "minecraft:block.chain.place" : "minecraft:block.chain.hit", 0.33, 0.8);
        }
    }

    /** Follow the spill over the lip of each block in the order it was reached. */
    static void seep(CueKit k) {
        int since = k.age() - Math.max(0, k.integer("delay", 0));
        if (since < 0 || since >= 14) {
            return;
        }
        if (since == 0) {
            k.sound("minecraft:block.pointed_dripstone.drip_water", 0.17, 1.2);
        }
        double t = (since + 1.0) / 14;
        double slide = Math.min(1, t * 2);
        double down = Math.max(0, t * 2 - 1);
        Vec3 lip = new Vec3(0.11, 0.524, 0.52);
        drop(k, 0, 0x9182AE, new Vec3(-0.13, 0.523, -0.18),
                new Vec3(0.11 * slide, 0.524, 0.52 * slide), 0.06, 0.74 * (1 - down));
        drop(k, 1, 0xB0ABDB, lip, lip.add(-0.07 * down, -0.65 * down * down, 0),
                0.037, 0.8 * (1 - down * down));
    }

    /** A curse pulls loose from the item, chars at its tip and goes out. */
    static void cleanse(CueKit k) {
        double t = (k.age() + 1.0) / 13;
        Vec3 root = new Vec3(0, 0.15 + 0.64 * t * t, 0);
        Vec3 tip = new Vec3(0.17 * Math.sin(7 * t), 0.18 + 0.76 * t, -0.13 * t);
        drop(k, 0, k.age() < 8 ? 0x8E2545 : 0xFFAD50, root, tip, 0.067, Math.min(1, (1 - t) * 4));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4, 0.7);
        }
        if (k.at(10)) {
            k.point(k.brush("minecraft:ash"), k.anchor().add(tip), new Vec3(-0.02, 0.04, 0));
            k.sound("minecraft:block.fire.extinguish", 0.4, 1.6);
        }
    }
}
