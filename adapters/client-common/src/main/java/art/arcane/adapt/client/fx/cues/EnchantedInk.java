package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.MeshArt.taper;

/** Enchantments leave traces in the material they touch. All points are relative to that contact. */
final class EnchantedInk {
    static final double FEED_LENGTH = 0.9D;
    static final double FEED_HEAD_WIDTH = 0.07D;
    static final double FEED_TAIL_WIDTH = 0.01D;
    static final double FEED_ALPHA = 0.9D;
    private static final double FEED_MIN = 0.05D;
    private static final int FEED_POINTS = 8;
    static final double AWAKEN_RADIUS = 0.3D;
    static final double AWAKEN_LIFT = 0.25D;
    static final double AWAKEN_WIDTH = 0.04D;
    private static final double AWAKEN_TIP = 0.8D;
    private static final int AWAKEN_POINTS = 16;
    private static final int AWAKEN_RISE = 9;
    private static final int AWAKEN_GONE = 12;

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

    /** A violet curl winds up round the hand and ends in a green tip, then fades. */
    static void awaken(CueKit k) {
        double wake = phase(k, 0, AWAKEN_RISE);
        double strength = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((AWAKEN_GONE - k.age()) / 3.0D))
                * k.nearCamera(k.anchor());
        if (wake <= 0.0D || strength <= 0.0D) {
            return;
        }
        Vec3[] curl = new Vec3[AWAKEN_POINTS];
        for (int i = 0; i < AWAKEN_POINTS; i++) {
            double t = wake * i / (AWAKEN_POINTS - 1.0D);
            double angle = Math.PI * 2.0D * t;
            curl[i] = new Vec3(Math.cos(angle) * AWAKEN_RADIUS, AWAKEN_LIFT * t, Math.sin(angle) * AWAKEN_RADIUS);
        }
        int split = (int) Math.round((AWAKEN_POINTS - 1) * AWAKEN_TIP);
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), slice(curl, 0, split + 1), widths(split + 1, 0.4D, 1.0D))
                .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(strength));
        k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), slice(curl, split, AWAKEN_POINTS), widths(AWAKEN_POINTS - split, 1.0D, 0.1D))
                .tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(strength));
    }

    private static Vec3[] slice(Vec3[] points, int from, int to) {
        Vec3[] part = new Vec3[to - from];
        System.arraycopy(points, from, part, 0, part.length);
        return part;
    }

    private static double[] widths(int count, double first, double last) {
        double[] widths = new double[count];
        for (int i = 0; i < count; i++) {
            double t = count == 1 ? 0.0D : (double) i / (count - 1);
            widths[i] = AWAKEN_WIDTH * (first + (last - first) * t);
        }
        return widths;
    }

    /** Knot {@code index} of the feed curve the server sent as {@code x0..z3}, relative to the anchor. */
    static Vec3 knot(CueKit k, int index) {
        return new Vec3(k.number("x" + index, 0.0D), k.number("y" + index, 0.0D), k.number("z" + index, 0.0D));
    }

    /** Where the feed curve ends: the book. */
    static Vec3 book(CueKit k) {
        return k.anchor().add(knot(k, 3));
    }

    /** The tick the head of a feed starting at {@code start} reaches the book. */
    static int arrival(int start, int travel) {
        return start + travel - 1;
    }

    static Vec3 curve(Vec3[] knots, double t) {
        double u = 1.0D - t;
        return knots[0].multiply(u * u * u).add(knots[1].multiply(3.0D * u * u * t)).add(knots[2].multiply(3.0D * u * t * t))
                .add(knots[3].multiply(t * t * t));
    }

    /**
     * A violet ribbon running along the feed curve from the anchor to the book: its head leaves at {@code start} and
     * reaches the book after {@code travel} ticks, the tail two ticks behind and never more than {@link #FEED_LENGTH}
     * long. With {@code arrive} a green glint and a page turn mark the arrival at the book.
     */
    static void feed(CueKit k, int slot, int start, int travel, boolean arrive) {
        int into = k.age() - start;
        if (into < 0) {
            return;
        }
        Vec3[] knots = {knot(k, 0), knot(k, 1), knot(k, 2), knot(k, 3)};
        double head = Math.min(1.0D, (into + 1.0D) / travel);
        double tail = Math.max(0.0D, Math.min(1.0D, (into - 1.0D) / travel));
        tail = Math.max(tail, capped(knots, head));
        Vec3 tip = k.anchor().add(curve(knots, head));
        if (head - tail > 1.0E-3D && knots[3].subtract(knots[0]).length() > FEED_MIN) {
            Vec3[] points = new Vec3[FEED_POINTS];
            double[] widths = new double[FEED_POINTS];
            for (int i = 0; i < FEED_POINTS; i++) {
                double share = (double) i / (FEED_POINTS - 1);
                points[i] = curve(knots, tail + (head - tail) * share);
                widths[i] = FEED_TAIL_WIDTH + (FEED_HEAD_WIDTH - FEED_TAIL_WIDTH) * share;
            }
            double alpha = FEED_ALPHA * k.nearCamera(tip);
            if (alpha > 0.0D) {
                k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths)
                        .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(alpha));
            }
        }
        if (arrive && into == travel - 1) {
            Vec3 book = book(k);
            k.point(k.brush("adapt:xp_glint", "minecraft:happy_villager").tint(SkillMaterial.ENCHANTING_EXPERIENCE), book,
                    new Vec3(0.0D, 0.02D, 0.0D));
            k.sound(Id.minecraft("item.book.page_turn"), book, 0.35D, 1.2D + 0.2D * k.random().nextDouble());
        }
    }

    /** The lowest tail share that keeps the ribbon from {@code head} back no longer than {@link #FEED_LENGTH}. */
    private static double capped(Vec3[] knots, double head) {
        double run = 0.0D;
        Vec3 last = curve(knots, head);
        for (int step = 1; step <= 24; step++) {
            double t = head * (1.0D - step / 24.0D);
            Vec3 next = curve(knots, t);
            run += next.subtract(last).length();
            if (run > FEED_LENGTH) {
                return t;
            }
            last = next;
        }
        return 0.0D;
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

    /** Two short ends of a collar pull taut at the buckle, then one flicks loose. */
    static void bind(CueKit k) {
        double tug = phase(k, 0, 4);
        double flick = phase(k, 4, 4) - phase(k, 8, 4);
        Vec3 knot = new Vec3(0.19, 0.02, 0.29);
        taper(k, 0, 0xB9764D, 0.05, Looks.strength(k, 1, 4),
                knot.add(-0.31, -0.19 + 0.24 * tug, 0), knot.add(-0.13, -0.12 + 0.14 * tug, 0.06),
                knot, knot.add(0.12 + flick * 0.13, -0.15 + flick * 0.24, -0.08));
    }
}
