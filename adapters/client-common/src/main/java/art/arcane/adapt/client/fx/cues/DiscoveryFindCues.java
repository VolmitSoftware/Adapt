package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Discovery's marks for finds, notes and the armour the world lends: ink strokes, tallies, grit and closing plates. */
final class DiscoveryFindCues {
    static final int MAX_TALLY = 5;
    static final int HEART_POINTS = 21;
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb CLOVER = Rgb.of(0x7BC96A);
    private static final Rgb STONE = Rgb.of(0x96AABE);
    private static final Rgb STEEL = Rgb.of(0xDCE6F2);
    private static final Rgb BRINE = Rgb.of(0x7CC3E3);

    private DiscoveryFindCues() {
    }

    static void register(CueSet cues) {
        cues.cue("armor_gleam", 5, DiscoveryFindCues::armorGleam);
        cues.cue("armor_motes", 8, DiscoveryFindCues::armorMotes);
        cues.cue("brush_miss", 1, DiscoveryFindCues::brushMiss);
        cues.cue("brush_start", 3, DiscoveryFindCues::brushStart);
        cues.cue("clover_glint", 5, DiscoveryFindCues::cloverGlint);
        cues.cue("ink_slash", 3, DiscoveryFindCues::inkSlash);
        cues.cue("inked_heart", 10, DiscoveryFindCues::inkedHeart);
        cues.cue("jar_glint", 4, DiscoveryFindCues::jarGlint);
        cues.cue("luck_tally", 12, DiscoveryFindCues::luckTally);
        cues.cue("mend_droplets", 3, DiscoveryFindCues::mendDroplets);
        cues.cue("paw_print", 5, DiscoveryFindCues::pawPrint);
        cues.cue("polymath", 1, DiscoveryFindCues::polymath);
        cues.cue("unity", 1, DiscoveryFindCues::unity);
        cues.cue("world_armor", 6, DiscoveryFindCues::worldArmor);
    }

    /** A glint runs up one flank of the armoured body, from the knee to the shoulder. */
    static void armorGleam(CueKit k) {
        if (k.firstPersonActor() || !k.during(0, 3)) {
            return;
        }
        Vec3 side = CueKit.side(k.heading());
        Vec3 flank = k.anchor().add(side.multiply(0.34D)).add(k.heading().multiply(0.12D));
        k.point(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), flank.add(0.0D, 0.5D + 0.3D * k.age(), 0.0D), Vec3.ZERO);
    }

    /** Motes of the lending material gather in a ring and close on the body; a snap closes hard and at once. */
    static void armorMotes(CueKit k) {
        Rgb tint = k.color("tint", STONE);
        boolean snap = k.number("snap", 0.0D) > 0.0D;
        CueKit.Brush mote = k.brush("adapt:insight_mote", "minecraft:wax_off").tint(tint);
        if (snap) {
            if (k.at(0)) {
                k.ring(mote, k.at(0.0D, 0.9D, 0.0D), 0.85D, 12, -0.14D, 0.0D);
                k.ring(mote, k.at(0.0D, 0.4D, 0.0D), 0.7D, 8, -0.11D, 0.0D);
                k.sound("minecraft:block.stone.place", 0.5D, 0.7D);
            }
            return;
        }
        if (k.during(0, 5) && k.every(2)) {
            double strength = k.envelope(2, 3);
            double height = 0.3D + 0.2D * k.age();
            k.ring(mote, k.at(0.0D, height, 0.0D), 1.0D, scaled(5, strength), -0.06D, 0.01D);
            Id flake = k.id("flake", null);
            if (flake != null) {
                k.ring(k.brush(flake, Id.minecraft("white_ash")), k.at(0.0D, height + 0.5D, 0.0D), 0.8D, scaled(3, strength), -0.04D, 0.0D);
            }
        }
    }

    /** {@code points} at a 0 to 1 {@code strength}, before the shape scales them by density; at least one. */
    static int scaled(int points, double strength) {
        return (int) Math.max(1L, Math.round(points * Math.max(0.0D, Math.min(1.0D, strength))));
    }

    /** The brushed face slumps with nothing in it: a few crumbs of the block settle and the sand gives. */
    static void brushMiss(CueKit k) {
        CueKit.Brush grit = k.block(k.id("block", Id.minecraft("suspicious_sand")));
        int crumbs = k.count(4);
        for (int crumb = 0; crumb < crumbs; crumb++) {
            k.point(grit, k.at(k.gauss(0.2D), 0.0D, k.gauss(0.2D)), new Vec3(0.0D, -0.03D, 0.0D));
        }
        k.sound("minecraft:block.sand.break", 0.4D, 0.8D);
    }

    /** The first stroke: a row of grit pushed across the face ahead of the brush, then one mote of interest lifts off it. */
    static void brushStart(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            Vec3 side = CueKit.side(heading);
            Vec3 edge = k.at(0.0D, 0.12D, 0.0D).add(heading.multiply(-0.25D));
            k.line(k.block(k.id("block", Id.minecraft("suspicious_sand"))), edge.subtract(side.multiply(0.3D)), edge.add(side.multiply(0.3D)),
                    3, heading.multiply(0.08D).add(0.0D, 0.03D, 0.0D));
        }
        if (k.at(2)) {
            k.point(k.brush("adapt:insight_mote", "minecraft:enchant"), k.at(0.0D, 0.2D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /** Four green glints open as a clover over the find, then a gold one lifts out of its middle. */
    static void cloverGlint(CueKit k) {
        Vec3 heart = k.at(0.0D, 0.7D, 0.0D);
        if (k.at(0)) {
            CueKit.Brush leaf = k.brush("adapt:xp_glint", "minecraft:happy_villager").tint(CLOVER);
            for (int petal = 0; petal < 4; petal++) {
                double angle = Math.PI * 0.5D * petal + Math.PI * 0.25D;
                k.point(leaf, heart.add(Math.cos(angle) * 0.22D, 0.0D, Math.sin(angle) * 0.22D), Vec3.ZERO);
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.7D);
        }
        if (k.at(3)) {
            k.point(k.brush("adapt:insight_mote", "minecraft:wax_on").tint(GOLD), heart, new Vec3(0.0D, 0.05D, 0.0D));
        }
    }

    /** The notes strike through the creature: an ink stroke drawn corner to corner across its chest, a third each tick. */
    static void inkSlash(CueKit k) {
        if (!k.during(0, 2)) {
            return;
        }
        Vec3 side = CueKit.side(k.look());
        Vec3 down = side.multiply(0.85D).add(0.0D, -0.85D, 0.0D);
        Vec3 start = k.at(0.0D, 1.3D, 0.0D).subtract(side.multiply(0.42D));
        k.streak(k.brush("adapt:ink_stroke", "minecraft:squid_ink"), start.add(down.multiply((k.age() + 0.5D) / 3.0D)), down);
        if (k.at(2)) {
            k.point(k.brush("adapt:ink", "minecraft:squid_ink"), start.add(down), new Vec3(0.0D, -0.02D, 0.0D));
            k.sound("minecraft:item.ink_sac.use", 0.5D, 1.3D);
        }
    }

    /** A heart is inked over the won animal's head, drawn from its point round both lobes and back. */
    static void inkedHeart(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.ink_sac.use", 0.5D, 1.1D);
        }
        if (!k.during(0, 6)) {
            return;
        }
        Vec3 side = CueKit.side(k.look());
        Vec3 center = k.at(0.0D, 1.9D, 0.0D);
        CueKit.Brush ink = k.brush("adapt:ink_dot", "minecraft:squid_ink");
        int from = HEART_POINTS * k.age() / 7;
        int until = HEART_POINTS * (k.age() + 1) / 7;
        for (int point = from; point < until; point++) {
            k.point(ink, heart(center, side, point), Vec3.ZERO);
        }
    }

    /** Point {@code index} of the heart outline around {@code center}, in the upright plane along {@code side}. */
    static Vec3 heart(Vec3 center, Vec3 side, int index) {
        double t = Math.PI * 2.0D * index / HEART_POINTS + Math.PI;
        double across = 16.0D * Math.pow(Math.sin(t), 3.0D);
        double up = 13.0D * Math.cos(t) - 5.0D * Math.cos(2.0D * t) - 2.0D * Math.cos(3.0D * t) - Math.cos(4.0D * t);
        return center.add(side.multiply(across * 0.02D)).add(0.0D, up * 0.02D, 0.0D);
    }

    /** The specimen goes under glass: a ring of motes closes down like a lid and one glint is left on it. */
    static void jarGlint(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:insight_mote", "minecraft:enchant"), k.at(0.0D, 0.75D, 0.0D), 0.3D, 6, -0.03D, -0.05D);
            k.sound("minecraft:item.bottle.fill", 0.4D, 1.5D);
        }
        if (k.at(3)) {
            k.point(k.brush("adapt:tide_glint", "minecraft:wax_off"), k.at(0.0D, 0.55D, 0.0D), Vec3.ZERO);
        }
    }

    /** The luck bank is tallied in gold strokes ahead of the player, one at a time; the fifth strikes the four through. */
    static void luckTally(CueKit k) {
        if (!k.every(2)) {
            return;
        }
        int mark = k.age() / 2;
        if (mark >= tallies(k.number("bank", 0.0D))) {
            return;
        }
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        Vec3 board = k.anchor().add(heading.multiply(1.9D)).add(0.0D, 1.35D, 0.0D);
        CueKit.Brush stroke = k.brush("adapt:tally_mark", "minecraft:wax_on");
        if (mark == MAX_TALLY - 1) {
            k.streak(stroke, board, side.add(0.0D, 0.45D, 0.0D));
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
            return;
        }
        k.streak(stroke, board.add(side.multiply((mark - 1.5D) * 0.14D)), Vec3.UP);
    }

    /** Strokes a bank of {@code bank} (0 to 1) shows: one for any find, five when the bank is full. */
    static int tallies(double bank) {
        return 1 + (int) Math.round(Math.max(0.0D, Math.min(1.0D, bank)) * (MAX_TALLY - 1));
    }

    /** Brine beads off the mended gear in front of the player and one glint is left where it knit. */
    static void mendDroplets(CueKit k) {
        Vec3 gear = k.anchor().add(k.heading().multiply(1.6D)).add(0.0D, 1.1D, 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("adapt:spring", "minecraft:splash").tint(BRINE), gear, Vec3.UP, 55.0D, 6, 0.04D, 0.09D);
        }
        if (k.at(2)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:wax_on"), gear, Vec3.ZERO);
        }
    }

    /** The pet's kill goes in the notes: two paw prints are stamped on the ground in ink, one after the other. */
    static void pawPrint(CueKit k) {
        if (!k.at(0) && !k.at(3)) {
            return;
        }
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        double step = k.at(0) ? -1.0D : 1.0D;
        k.lay(k.brush("adapt:paw_print", "minecraft:squid_ink"), k.at(0.0D, 0.04D, 0.0D).add(side.multiply(0.16D * step))
                .add(heading.multiply(0.2D * step)), Vec3.UP);
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.4D, 1.5D);
        }
    }

    /** One gold mote for each practised skill stands in an arc over the head and lifts away. */
    static void polymath(CueKit k) {
        int skills = Math.max(1, Math.min(8, k.integer("skills", 1)));
        k.arc(k.brush("adapt:insight_mote", "minecraft:wax_on").tint(GOLD), k.at(0.0D, 0.75D, 0.0D), k.heading(), 0.5D, 22.0D * skills,
                skills, 0.0D, 0.02D);
        k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.9D);
    }

    /** The shared experience winds once round the shoulders as three motes and is gone. */
    static void unity(CueKit k) {
        k.spiral(k.brush("adapt:insight_mote", "minecraft:wax_on"), k.at(0.0D, -0.7D, 0.0D), Vec3.UP, 0.45D, 0.4D, 0.5D, 3,
                k.random().nextDouble() * 360.0D, 0.03D, 0.0D);
        k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.7D);
    }

    /** The world's armour changes: a ring of stone grit lifts off the ground and closes on the body as it climbs. */
    static void worldArmor(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.5D, 0.7D);
            k.sound("minecraft:block.amethyst_block.step", 0.3D, 1.2D);
        }
        if (!k.during(0, 4)) {
            return;
        }
        double armor = Math.max(1.0D, Math.min(20.0D, k.number("armor", 4.0D)));
        double radius = 0.95D - 0.12D * k.age();
        k.ring(k.brush("adapt:rock_chip", "minecraft:white_ash").tint(STONE), k.at(0.0D, 0.08D + 0.32D * k.age(), 0.0D), radius,
                scaled(6 + (int) (armor * 0.5D), k.envelope(1, 3)), -0.03D, 0.1D);
    }
}
