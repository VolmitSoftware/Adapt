package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.MeshArt.taper;

/** Enchantments leave traces in the material they touch. All points are relative to that contact. */
final class EnchantedInk {
    private EnchantedInk() {
    }

    private static double phase(CueKit k, int start, int ticks) {
        return Shells.ease((k.age() + 1.0 - start) / ticks);
    }

    /** Two page corners curl across the spine, catching on the second page turn. */
    static void reroll(CueKit k) {
        for (int i = 0; i < 2; i++) {
            double t = phase(k, 1 + i * 3, 5);
            double lift = 4 * t * (1 - t);
            double x = 0.38 - 0.76 * t;
            taper(k, i, Looks.tint(k), 0.075, lift, new Vec3(0, 0.66, 0),
                    new Vec3(x * 0.51, 0.74 + lift * 0.29, 0.06),
                    new Vec3(x, 0.77 + lift * 0.32, 0.16), new Vec3(x + 0.04, 0.79 + lift * 0.2, 0.24));
        }
    }

    /** A loose bookmark flies free of the table, unwinds, then trails into a spark. */
    static void flourish(CueKit k) {
        double rise = phase(k, 0, 13);
        double tail = phase(k, 8, 15);
        Vec3 tip = new Vec3(0.68 * rise - 0.46 * tail, 0.16 + 1.12 * rise, -0.42 * rise);
        taper(k, 0, 0xC397F5, 0.062, Looks.strength(k, 2, 9),
                new Vec3(-0.29 + tail, 0.09 + tail, 0.19 - 0.6 * tail),
                new Vec3(-0.46 + 0.85 * tail, 0.24 + rise * 0.36 + tail * 0.5, 0.26 - tail * 0.4),
                new Vec3(0.18 + 0.6 * rise - tail * 0.3, 0.27 + rise * 0.45 + tail * 0.39, -0.14), tip);
        if (k.at(12)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:end_rod"), k.anchor().add(tip), new Vec3(-0.035, 0.05, 0));
        }
    }

    /** A gold seam is uncovered in three steps like the lintel of a ruin. */
    static void ruin(CueKit k) {
        double top = phase(k, 3, 6);
        taper(k, 0, 0xD6AA5A, 0.044, Looks.strength(k, 3, 6), new Vec3(-0.32, 0.34, -0.21),
                new Vec3(-0.29, 0.39 + phase(k, 0, 4) * 0.32, -0.18),
                new Vec3(-0.25 + 0.57 * top, 0.4 + 0.34 * phase(k, 0, 4), -0.25),
                new Vec3(-0.23 + 0.56 * top, 0.45 + 0.33 * phase(k, 0, 4) - 0.27 * phase(k, 8, 4), -0.23));
    }

    static void salvage(CueKit k) {
        for (int i = 0; i < 3; i++) {
            double pull = phase(k, i, 7);
            Vec3 chip = new Vec3((i - 0.85) * (0.71 - 0.51 * pull), 0.49 * pull * pull - i * 0.08,
                    (i == 1 ? 0.78 : -0.49) * (1 - pull));
            taper(k, i, Looks.tint(k), 0.073, 1 - pull * pull, chip, chip.add(-0.07, 0.07, 0.05),
                    chip.add(0.02, 0.16 + 0.12 * pull, 0));
        }
    }

    static void reforge(CueKit k) {
        double hit = phase(k, 2, 4);
        double cool = phase(k, 6, 9);
        Vec3 weld = new Vec3(0.34, 0.28 - hit * 0.46, 0.32);
        taper(k, 0, 0xFFD69A, 0.075 - 0.04 * cool, Looks.strength(k, 2, 5),
                weld.add(-0.25, 0.16 - hit * 0.12, -0.04), weld, weld.add(0.16 + cool * 0.27, 0.07 * cool, 0.13));
        if (k.flag("pressed") && k.at(5)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:wax_on"), k.anchor().add(weld), new Vec3(0.08, 0.09, 0));
        }
    }

    static void awaken(CueKit k) {
        double wake = phase(k, 0, 9);
        double curl = phase(k, 5, 6);
        taper(k, 0, 0xFAD65A, 0.05, Looks.strength(k, 2, 4), new Vec3(-0.26, -0.74 + curl, 0.24),
                new Vec3(-0.53, -0.58 + wake * 0.65, 0.17), new Vec3(-0.31, -0.33 + wake * 0.71, 0.35),
                new Vec3(-0.49 - 0.14 * curl, -0.12 + wake * 0.79, 0.25));
    }

    /** The fist drives a hooked barb down through the hit and pulls it back. */
    static void hex(CueKit k) {
        double jab = phase(k, 0, 3) - phase(k, 4, 6);
        Vec3 knuckle = new Vec3(0.61 - jab * 0.34, 0.32 - jab * 0.4, 0.26);
        taper(k, 0, 0x7A3BB5, 0.084, Looks.strength(k, 1, 4), knuckle.add(0.17, 0.25, -0.17), knuckle,
                knuckle.add(-0.18, -0.23 * jab, -0.02), knuckle.add(-0.31, -0.09 * jab, 0.09));
    }

    static void ripen(CueKit k) {
        double bow = phase(k, 3, 6);
        taper(k, 0, 0xB4D766, 0.047, bow * Looks.strength(k, 1, 4), new Vec3(-0.09, 0.62, 0.06),
                new Vec3(-0.04, 0.91, 0), new Vec3(0.08 + bow * 0.18, 1.08 - bow * 0.1, 0.04),
                new Vec3(0.08 + bow * 0.31, 1.15 - bow * 0.38, 0.13));
    }

    /** A vertical tear opens from the middle and closes from the bottom. */
    static void rift(CueKit k) {
        double close = phase(k, 6, 6);
        double gap = phase(k, 0, 4) * (1 - close);
        for (int i = 0; i < 2; i++) {
            double x = i == 0 ? -0.23 : 0.14;
            taper(k, i, i == 0 ? 0x965AE6 : 0x49346D, 0.069, gap, new Vec3(0.06, -0.71 + close, 0.14),
                    new Vec3(x * gap, -0.23 + close * 0.62, 0.19), new Vec3(0.08 + x * gap, 0.24, 0.05),
                    new Vec3(-0.04, 0.58, 0.08));
        }
    }

    static void draw(CueKit k) {
        double tension = phase(k, 0, 8);
        Vec3 aim = k.heading();
        Vec3 bow = aim.multiply(0.66).add(CueKit.side(aim).multiply(0.31)).add(0, -0.39, 0);
        taper(k, 0, 0xB4F05A, 0.026, Looks.strength(k, 2, 4), bow.add(0, 0.21, 0),
                bow.add(aim.multiply(-0.22 * tension)), bow.add(0, -0.29, 0));
    }

    /** A bright edge travels along the golem's shoulder plate and locks into the joint. */
    static void inscribe(CueKit k) {
        double settle = phase(k, 0, 5);
        double slide = phase(k, 4, 7);
        taper(k, 0, Looks.tint(k), 0.056, Looks.strength(k, 2, 5),
                new Vec3(-0.91 + slide * 0.31, 0.87 - settle * 0.36, 0.23),
                new Vec3(-0.67, 0.82 - settle * 0.48, 0.37),
                new Vec3(-0.54 + slide * 0.28, 0.76 - settle * 0.44, 0.38),
                new Vec3(-0.46 + slide * 0.29, 0.72 - settle * 0.51, 0.25));
    }

    static void lift(CueKit k) {
        double pull = phase(k, 1, 10);
        double lead = phase(k, 0, 7);
        taper(k, 0, Looks.tint(k), 0.046, Looks.strength(k, 2, 4),
                new Vec3(-0.47, 0.06 + pull, 0.46), new Vec3(-0.55, 0.25 + 1.24 * pull, 0.38),
                new Vec3(-0.43, 0.39 + 1.43 * lead, 0.22), new Vec3(-0.53, 0.41 + 1.61 * lead, 0.18));
    }

    /** Two short ends of a collar pull taut at the buckle, then one flicks loose. */
    static void bind(CueKit k) {
        double tug = phase(k, 0, 4);
        double flick = phase(k, 4, 4) - phase(k, 8, 4);
        Vec3 knot = new Vec3(0.19, 0.02, 0.29);
        taper(k, 0, 0xB9764D, 0.05, Looks.strength(k, 1, 4),
                knot.add(-0.31, -0.19 + 0.24 * tug, 0), knot.add(-0.13, -0.12 + 0.14 * tug, 0.06),
                knot, knot.add(0.12 + flick * 0.13, -0.15 + flick * 0.24, -0.08));
    }

    static void soak(CueKit k) {
        double fall = phase(k, 0, 4);
        double spread = phase(k, 3, 6);
        Vec3 drop = new Vec3(-0.18 * spread, 0.81 - fall * 0.48, 0.18);
        taper(k, 0, 0xAD75C8, 0.071, Looks.strength(k, 1, 3),
                drop.add(-0.06, 0.21 * (1 - spread), -0.07), drop,
                drop.add(0.07 + 0.33 * spread, -0.07, 0.09 - spread * 0.21));
    }

    static void stamp(CueKit k) {
        double stop = phase(k, 0, 3);
        double skid = phase(k, 2, 6);
        taper(k, 0, 0xE8E2D6, 0.061, Looks.strength(k, 1, 3), new Vec3(-0.21, 0.84 - stop * 0.4, 0.71 - skid),
                new Vec3(-0.19, 0.61 - stop * 0.24, 0.35 - skid * 0.83),
                new Vec3(-0.09, 0.53 - stop * 0.19, 0.21 - skid * 0.89));
    }

    static void down(CueKit k) {
        double drift = phase(k, 0, 8);
        Vec3 quill = new Vec3(0.32 + 0.25 * drift, 0.08 + 0.48 * drift * (1 - drift), -0.12);
        taper(k, 0, 0xF4F1FF, 0.062, Looks.strength(k, 1, 3), quill.add(-0.12, 0, 0.08), quill,
                quill.add(0.08, 0.07, -0.13), quill.add(0.13, 0.21 - 0.23 * drift, -0.15));
    }

    static void cushion(CueKit k) {
        double press = phase(k, 0, 3) - phase(k, 3, 5);
        for (int i = 0; i < 2; i++) {
            double side = i == 0 ? -1 : 1;
            taper(k, i, 0xD6EDFF, 0.037, Looks.strength(k, 1, 4), new Vec3(side * 0.1, 0.18 - 0.13 * press, 0),
                    new Vec3(side * 0.33, 0.08, 0.15), new Vec3(side * (0.48 + 0.29 * press), 0.29 - 0.21 * press, 0.05));
        }
    }

    static void scuff(CueKit k) {
        double scrape = phase(k, 0, 6);
        Vec3 toe = new Vec3(-0.13, 0.04, 0.1);
        taper(k, 0, 0xD4BA89, 0.029, Looks.strength(k, 1, 4), toe, toe.add(0.12, 0.02, 0.22 * scrape),
                toe.add(0.1, 0.13 * scrape, 0.51 * scrape));
    }
}
