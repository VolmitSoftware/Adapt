package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Herbalism's secondary cues: pops, ticks, fails and side effects that used to be tinted vanilla particles. */
final class HerbalismHitCues {
    private static final int LORE_MOTES = 6;
    private static final int LORE_POINTS_PER_PAIR = 20;
    private static final Rgb WILT = Rgb.of(0x7A5A2A);
    private static final Rgb FOOD_AMBER = Rgb.of(0xC8963C);
    private static final Rgb MYCELIUM = Rgb.of(0x8A7A9A);
    private static final Rgb FLUFF = Rgb.of(0xF4F4EC);
    private static final Rgb CAP_RED = Rgb.of(0xB8322A);
    private static final Rgb CAP_BROWN = Rgb.of(0x9A6A44);
    private static final Rgb DIAMOND = Rgb.of(0x6CE6E8);
    private static final Rgb EMERALD = Rgb.of(0x3CD070);
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb WARM = Rgb.of(0xF08A3A);
    private static final Rgb LEAF_GREEN = Rgb.of(0x78DC5A);
    /** Farthest the compost cascade's rings reach from the composter's centre, in blocks. */
    private static final double CASCADE_REACH = 1.5D;

    private HerbalismHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pollinate", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:falling_nectar"), k.at(0, 0.18, 0), new Vec3(0.008, -0.02, 0));
            }
        });
        cues.cue("bee_pulse", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:wax_on"), k.at(0, 0.07, 0), new Vec3(0, 0.02, 0));
            }
        });
        cues.cue("cascade_ring", 16, HerbalismHitCues::cascadeRing);
        cues.cue("compost_ready", 18, HerbalismHitCues::compostReady);
        cues.cue("leaf_compost", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:composter"), k.at(0, 0.08, 0), new Vec3(0, 0.05, 0));
            }
        });
        cues.cue("valuable", 16, HerbalismHitCues::valuable);
        cues.cue("spin_silk", 11, HerbalismHitCues::silk);
        cues.cue("cap_pair", 15, HerbalismHitCues::caps);
        cues.cue("mycelium", 14, HerbalismHitCues::mycelium);
        cues.cue("grass_blades", 13, HerbalismHitCues::grass);
        cues.cue("catch_pluck", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.grass.break", 0.2, 1.45);
            }
        });
        cues.cue("pocket_full", 10, HerbalismHitCues::pocketFull);
        cues.cue("hunger_guard", 14, HerbalismHitCues::hungerGuard);
        cues.cue("hunger_break", 10, HerbalismHitCues::hungerBreak);
        cues.cue("seed_land", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:composter"), k.at(0, 0.02, 0), new Vec3(-0.01, 0.03, 0));
            }
        });
        cues.cue("bloom_front", 8, HerbalismHitCues::bloomFront);
        cues.cue("bloom_settle", 14, HerbalismHitCues::bloomSettle);
        cues.cue("bloom_fail", 10, HerbalismHitCues::bloomFail);
        cues.cue("bloom_charge", 14, HerbalismHitCues::bloomCharge);
        cues.cue("cave_ripen", 1, (CueKit k) -> {
        });
        cues.cue("breath_refill", 1, (CueKit k) -> {
        });
        cues.cue("lore_glean", 10, HerbalismHitCues::loreGlean);
        cues.cue("planted_grip", 8, HerbalismHitCues::plantedGrip);
        cues.cue("planted_feet", 10, HerbalismHitCues::plantedFeet);
        cues.cue("stance_brace", 8, HerbalismTendrils::brace);
        cues.cue("arrow_pulse", 10, HerbalismHitCues::arrowPulse);
        cues.cue("supper_heal", 10, HerbalismHitCues::supperHeal);
        cues.cue("steep_swirl", 12, HerbalismTendrils::steam);
        cues.cue("vine_snare", 10, HerbalismTendrils::snare);
        cues.cue("warm_fists", 14, HerbalismHitCues::warmFists);
        cues.timed("warm_flush", 400, HerbalismHitCues::warmFlush);
        cues.cue("warm_knuckle", 8, HerbalismHitCues::warmKnuckle);
        cues.cue("graze_heal", 2, HerbalismHitCues::grazeHeal);
        cues.cue("seed_sow", 1, HerbalismHitCues::seedSow);
    }

    private static CueKit.Brush leaf(CueKit k) {
        return k.brush("adapt:leaf_fall", "minecraft:cherry_leaves");
    }

    private static CueKit.Brush pollen(CueKit k) {
        return k.brush("adapt:pollen", "minecraft:spore_blossom_air");
    }

    private static CueKit.Brush spore(CueKit k) {
        return k.brush("adapt:spore", "minecraft:mycelium");
    }

    private static CueKit.Brush bark(CueKit k) {
        return k.brush("adapt:bark", "minecraft:composter");
    }

    /**
     * The cascade's growth rolls out over the composter's rim ring by ring, a rising tick per ring. The rings stay on
     * the bin, at most a block and a half out, so they never run under the player standing at it.
     */
    private static void cascadeRing(CueKit k) {
        double reach = Math.min(CASCADE_REACH, Math.max(0.8D, k.number("radius", 4.0D) * 0.25D));
        double spread = Shells.ease((k.age() + 1.0D) / 12.0D);
        NatureLooks.sprouts(k, 0, k.at(0, 0.5D, 0), 0.5D + (reach - 0.5D) * spread, 0.3D, Looks.strength(k, 2.0D, 4.0D),
                LEAF_GREEN.packed());
        if (k.age() > 0 && k.age() <= 12 && k.age() % 3 == 0) {
            k.sound("minecraft:block.moss.place", 0.3D, 0.9D + (k.age() / 3) * 0.1D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.composter.fill", 0.8D, 1.25D);
        }
    }

    /** The full bin pushes a tapering stalk up out of its mouth, two leaves open on it, then it opens into a crown. */
    private static void compostReady(CueKit k) {
        double grow = Shells.ease((k.age() + 1.0D) / 8.0D);
        double fade = Looks.strength(k, 1.0D, 4.0D);
        Vec3 side = CueKit.side(k.heading());
        Vec3[] knots = new Vec3[4];
        for (int knot = 0; knot < knots.length; knot++) {
            double share = knot / 3.0D;
            double bend = knot == 1 ? 0.06D : knot == 2 ? -0.06D : 0.0D;
            knots[knot] = side.multiply(bend * grow).add(0.0D, 0.45D + 1.1D * share * grow, 0.0D);
        }
        MeshArt.taper(k, 2, SkillMaterial.HERBALISM_LEAF.packed(), 0.06D, fade, knots);
        for (int leaf = 0; leaf < 2; leaf++) {
            int opens = 4 + 2 * leaf;
            if (k.age() < opens) {
                continue;
            }
            double open = Shells.ease((k.age() - opens + 1.0D) / 3.0D);
            Vec3 out = side.multiply(leaf == 0 ? 1.0D : -1.0D);
            Vec3 axis = Vec3.UP.multiply(0.5D).add(out.multiply(0.4D + 0.5D * open)).normalize();
            k.mesh(3 + leaf, HerbalismArt.leaf(k.at(0, leaf == 0 ? 0.9D : 1.25D, 0), axis, k.heading(), 0.10D * open,
                    SkillMaterial.HERBALISM_LEAF.packed(), fade));
        }
        if (k.age() >= 7) {
            double open = Shells.ease((k.age() - 6.0D) / 5.0D);
            NatureLooks.bloom(k, 0, k.at(0, 1.6D, 0), 0.45D, 5, open, Looks.strength(k, 2.0D, 4.0D), LEAF_GREEN.packed());
        }
        if (k.at(8)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.composter.ready", 1.0D, 1.12D);
        }
    }

    /** A gem's glints climb out of the composter in a spiral and burst over it. */
    private static void valuable(CueKit k) {
        Id gem = k.id("gem", null);
        boolean diamond = gem != null && "diamond".equals(gem.path());
        boolean emerald = gem != null && "emerald".equals(gem.path());
        Rgb tint = diamond ? DIAMOND : emerald ? EMERALD : GOLD;
        CueKit.Brush glint = k.brush("adapt:ore_glint", "minecraft:wax_on").tint(tint);
        int rise = diamond ? 10 : emerald ? 8 : 6;
        if (k.age() <= rise) {
            Looks.swirl(k, 0, k.at(0, 0.2D, 0), 0.3D, 0.12D * rise + 0.2D, k.age() * 0.1D,
                    Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((rise + 1.0D - k.age()) / 3.0D)), tint.packed());
        }
        if (k.at(rise)) {
            k.scatter(glint, k.at(0, 0.3D + 0.12D * rise, 0), diamond ? 6 : 4, 0.15D, 0.06D);
            if (diamond) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 2.0D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_cluster.break", 0.5D, 1.7D);
        }
    }

    /** Silk pulled taut between two fingers, then let go. */
    private static void silk(CueKit k) {
        Vec3 hand = k.anchor().add(k.heading().multiply(0.42));
        Vec3 side = CueKit.side(k.heading());
        double pull = Shells.ease((k.age() + 1) / 6.0);
        double slack = 0.15 * (1 - pull) + 0.24 * Shells.ease((k.age() - 6) / 4.0);
        for (int i = 0; i < 2; i++) {
            Vec3[] line = new Vec3[9];
            double[] width = new double[9];
            for (int j = 0; j < 9; j++) {
                double t = j / 8.0;
                double y = (1 - 2 * i) * (t - 0.5) * 0.14 - slack * 4 * t * (1 - t);
                line[j] = side.multiply((t - 0.5) * (0.2 + 0.58 * pull)).add(0, y, 0);
                width[j] = 0.022;
            }
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, hand, line, width).tint(FLUFF.packed())
                    .alpha(1 - Shells.ease((k.age() - 6) / 4.0)));
        }
        if (k.at(5)) {
            k.sound("minecraft:block.wool.break", 0.23, 1.6);
        }
    }

    /** Two tiny caps pop up beside the boot, one a beat late. */
    private static void caps(CueKit k) {
        for (int i = 0; i < 2; i++) {
            double open = Shells.ease((k.age() + 1 - 3 * i) / 5.0) * Shells.ease((15 - k.age()) / 5.0);
            if (open == 0) {
                continue;
            }
            double h = open * (0.23 - i * 0.09);
            Vec3 stem = new Vec3(0.37 + i * 0.17, 0, 0.13 - i * 0.21);
            k.mesh(2 * i, WorldMeshes.box(k.anchor(), new Transform(stem.add(0, h / 2, 0),
                    Quat.IDENTITY, new Vec3(0.057, h, 0.057), Quat.IDENTITY)).tint(0xFFEDD3));
            k.mesh(2 * i + 1, WorldMeshes.box(k.anchor(), new Transform(stem.add(0, h, 0),
                    Quat.axisAngle(0, 0, 1, i == 0 ? 0.16F : -0.24F), new Vec3(h, h * 0.42, h), Quat.IDENTITY))
                    .tint(k.flag("brown") ? CAP_BROWN.packed() : CAP_RED.packed()));
            if (k.at(3 * i)) {
                k.sound("minecraft:block.fungus.place", 0.2, 1.18 + 0.36 * i);
            }
        }
    }

    private static void mycelium(CueKit k) {
        Vec3 foot = k.at(-0.17, 0.035, 0);
        for (int i = 0; i < 3; i++) {
            double reach = Shells.ease((k.age() + 1 - i * 2) / 6.0);
            Vec3 joint = new Vec3(-0.18, 0, 0.09);
            Vec3[] root = {Vec3.ZERO, joint, new Vec3(-0.29 - 0.07 * i, 0, 0.31 - i * 0.2).multiply(reach),
                    new Vec3(-0.47, 0.02, 0.34 - i * 0.28).multiply(reach)};
            root[1] = joint.multiply(reach);
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, foot, root, new double[]{0.058, 0.034, 0.025, 0.002})
                    .tint(0xE2C8F4).alpha(reach * (1 - Shells.ease((k.age() - 9) / 4.0))));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.23, 0.76);
        }
    }

    private static void grass(CueKit k) {
        for (int i = 0; i < 4; i++) {
            double grow = Shells.ease((k.age() + 1 - i) / 5.0);
            double bend = (i - 1.7) * 0.08 + 0.07 * Math.sin(k.age() * 0.55 + i);
            double h = (0.16 + i % 3 * 0.07) * grow;
            Vec3[] blade = {Vec3.ZERO, new Vec3(0, h * 0.62, 0), new Vec3(bend * grow, h, 0.02)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.at(0.31 + 0.043 * i, 0.02, 0.12 * Math.sin(i * 2)),
                    blade, new double[]{0.045, 0.066, 0.001}).tint(i % 2 == 0 ? 0x95CF59 : 0xD4EE76)
                    .alpha(grow * Shells.ease((13 - k.age()) / 4.0)));
        }
        if (k.at(2)) {
            k.sound("minecraft:block.grass.place", 0.22, 1.3);
        }
    }

    /** Pockets are full: two wilted leaves slip off the hip and fall. */
    private static void pocketFull(CueKit k) {
        Vec3 side = CueKit.side(k.heading()).multiply(0.35D);
        if (k.at(0)) {
            k.point(leaf(k).tint(WILT), k.anchor().add(side), side.multiply(0.1D).add(0, -0.03D, 0));
            k.point(leaf(k).tint(WILT), k.anchor().subtract(side), side.multiply(-0.1D).add(0, -0.03D, 0));
            k.sound("minecraft:block.note_block.bass", 0.4D, 0.8D);
        }
        if (k.at(4)) {
            k.scatter(k.dust(WILT, 0.8F), k.at(0, -0.6D, 0), 3, 0.2D, 0.0D);
        }
    }

    /**
     * Food takes the hit: crumbs and two leaves shake off the body at the waist and fall to the ground, with a chewing
     * crunch. The owner in first person gets none in front of the view.
     */
    private static void hungerGuard(CueKit k) {
        int crumbs = Math.min(6, Math.max(2, k.integer("intensity", 4)));
        double floor = k.ground().y();
        Vec3 look = CueKit.flat(k.look());
        boolean skipFront = k.firstPersonActor() && look.lengthSquared() > 1.0E-6D;
        Vec3 ahead = skipFront ? look.normalize() : Vec3.ZERO;
        for (int crumb = 0; crumb < crumbs; crumb++) {
            Vec3 out = ring(crumb, crumbs, ahead, skipFront);
            HerbalismArt.crumb(k, crumb, k.anchor().add(out.multiply(0.35D)).add(0.0D, 0.9D, 0.0D), out.multiply(0.03D),
                    floor, 0.05D, (crumb % 2 == 0 ? FOOD_AMBER : SkillMaterial.HERBALISM_ROOT).packed(), 0, 8, 14, 1.0D);
        }
        if (k.at(1)) {
            for (int leaf = 0; leaf < 2; leaf++) {
                Vec3 out = ring(leaf, 2, ahead, skipFront);
                k.point(leaf(k).tint(SkillMaterial.HERBALISM_LEAF), k.anchor().add(out.multiply(0.35D)).add(0.0D, 0.9D, 0.0D),
                        out.multiply(0.02D).add(0.0D, -0.03D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.35D, 0.7D);
            k.sound("minecraft:block.grass.break", 0.3D, 0.8D);
        }
    }

    /** Direction of piece {@code index} of {@code count} round the body, leaving out the 90 degrees ahead when asked. */
    static Vec3 ring(int index, int count, Vec3 ahead, boolean skipFront) {
        double from = skipFront ? Math.atan2(ahead.z(), ahead.x()) + Math.toRadians(45.0D) : 0.0D;
        double span = skipFront ? Math.toRadians(270.0D) : Math.PI * 2.0D;
        double angle = from + span * (index + 0.5D) / count;
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }

    /** The shell gives: wilted leaves drop round the feet and a stale puff follows. */
    private static void hungerBreak(CueKit k) {
        double drop = Shells.ease((k.age() + 1.0D) / 8.0D);
        NatureLooks.wreath(k, 0, k.at(0, -0.3D - 0.6D * drop, 0), 0.5D + 0.15D * drop, 0.25D, Looks.strength(k, 1.0D, 4.0D),
                WILT.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.big_dripleaf.tilt_down", 0.5D, 0.7D);
        }
        if (k.at(4)) {
            k.cone(k.brush("adapt:smoke_volume", "minecraft:smoke"), k.at(0, -0.8D, 0), Vec3.UP, 30.0D, 2, 0.01D, 0.03D);
        }
    }

    /** At the creeping edge a few small caps push up through the new mycelium. */
    private static void bloomFront(CueKit k) {
        NatureLooks.creep(k, 0, k.at(0, 0.0D, 0), 0.2D + 0.3D * Shells.ease((k.age() + 1.0D) / 4.0D),
                Looks.strength(k, 1.0D, 3.0D), MYCELIUM.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.fungus.place", 0.45D, 0.75D);
        }
        if (k.at(2)) {
            Rgb cap = k.random().nextBoolean() ? CAP_RED : CAP_BROWN;
            k.scatter(k.dust(cap, 0.9F), k.at(0, 0.1D, 0), 3, 0.25D, 0.02D);
        }
    }

    /** When the bloom is done a light fall of spores settles over the patch. */
    private static void bloomSettle(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        if (k.age() < 12 && k.every(3)) {
            for (int i = 0; i < 3; i++) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                double r = Math.sqrt(k.random().nextDouble()) * radius;
                k.point(spore(k), k.at(Math.cos(angle) * r, 1.6D + k.random().nextDouble() * 0.6D, Math.sin(angle) * r),
                        new Vec3(k.gauss(0.01D), -0.03D, k.gauss(0.01D)));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.moss_carpet.place", 0.35D, 0.8D);
            k.sound("minecraft:block.fungus.place", 0.35D, 0.9D);
        }
    }

    /** The bloom will not take: a few spores droop and sink back into the block. */
    private static void bloomFail(CueKit k) {
        double close = Shells.ease((k.age() + 1.0D) / 8.0D);
        NatureLooks.bloom(k, 0, k.at(0, 0.02D, 0), 0.35D, 5, 0.7D * (1.0D - close), Looks.strength(k, 1.0D, 4.0D), WILT.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bass", 0.5D, k.number("pitch", 0.75D));
        }
        if (k.at(5)) {
            k.scatter(k.dust(WILT, 0.7F), k.at(0, -0.1D, 0), 2, 0.15D, 0.0D);
        }
    }

    /** Spores roll in along the ground to the bloom's seed point under a shrinking grey creep, then the bloom fires upward. */
    private static void bloomCharge(CueKit k) {
        Vec3 ground = k.ground();
        if (k.age() <= 8) {
            double close = Shells.ease((k.age() + 1.0D) / 9.0D);
            NatureLooks.creep(k, 0, ground, 1.2D - 0.9D * close, Looks.strength(k, 1.0D, 4.0D), MYCELIUM.packed());
        }
        if (k.at(0)) {
            CueKit.Brush spore = spore(k);
            int spores = k.count(8);
            for (int i = 0; i < spores; i++) {
                Vec3 out = HerbalismArt.round(360.0D * i / spores);
                k.point(spore, ground.add(out.multiply(1.2D)).add(0.0D, 0.05D, 0.0D), out.multiply(-1.2D / 8.0D));
            }
        }
        if (k.at(9)) {
            k.cone(spore(k), k.anchor(), Vec3.UP, 25.0D, k.count(10), 0.12D, 0.3D);
            k.sound("minecraft:block.moss.place", 0.5D, 0.8D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fungus.place", 0.4D, 0.6D);
        }
    }

    /**
     * Glyph motes lift off the harvested crops as the lesson is taken in and a stream of them runs on to the player, one
     * more pair for every twenty points paid.
     */
    private static void loreGlean(CueKit k) {
        Looks.gather(k, 0, k.anchor(), 0.6D, 0.8D, Rgb.of(0xB07CFF).packed());
        Vec3 toward = k.vector("toward", Vec3.ZERO);
        if (k.every(2)) {
            int motes = Math.min(LORE_MOTES, 1 + k.integer("points", 0) / LORE_POINTS_PER_PAIR * 2);
            double along = (k.age() + 1.0D) / k.lifetime();
            for (int mote = 0; mote < motes; mote++) {
                Vec3 spread = HerbalismArt.round(mote * 360.0D / motes + k.age() * 20.0D).multiply(0.15D * (1.0D - along));
                Vec3 at = k.anchor().add(0.0D, 0.4D, 0.0D).add(toward.multiply(along)).add(spread);
                k.point(k.brush("adapt:glyph", "minecraft:enchant")
                        .tint(mote % 2 == 0 ? SkillMaterial.HERBALISM_LEAF : SkillMaterial.HERBALISM_POLLEN), at, toward.multiply(0.02D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.3D, 1.6D);
        }
    }

    /** The kept item comes back to the off hand; the root layer shows the grip, so only the sounds. */
    private static void plantedGrip(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.5D, 0.9D);
        }
        if (k.at(7)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.2D);
        }
    }

    /** A few soil flecks kick up over the sown patch; the sprouts themselves show where seeds went. */
    private static void seedSow(CueKit k) {
        if (k.at(0)) {
            double radius = Math.max(1.0D, k.number("radius", 1.0D));
            k.scatter(k.brush("adapt:dirt_clod", "minecraft:composter"), k.at(0, 0.1D, 0), k.count(Math.min(8, (int) Math.round(radius * 3.0D))), radius * 0.6D, 0.04D);
            k.sound("minecraft:item.crop.plant", 0.6D, 1.25D);
            if (k.flag("many")) {
                k.sound("minecraft:block.rooted_dirt.place", 0.5D, 1.35D);
            }
        }
    }

    /** Each growth pulse marks the seeded arrow's reach with one sprout ring. */
    private static void arrowPulse(CueKit k) {
        double reach = Math.max(1.0D, k.number("radius", 2.0D));
        double rise = Shells.ease((k.age() + 1.0D) / 4.0D);
        NatureLooks.sprouts(k, 0, k.at(0, -0.6D, 0), reach * (0.7D + 0.3D * rise), 0.3D * rise, Looks.strength(k, 1.0D, 4.0D),
                LEAF_GREEN.packed());
    }

    /** The pet's meal: a heart lifts free. */
    private static void supperHeal(CueKit k) {
        if (k.at(0)) {
            k.scatter(leaf(k), k.at(0, -0.2D, 0), 3, 0.2D, 0.02D);
        }
        if (k.at(4)) {
            k.point(k.brush("minecraft:heart", "minecraft:heart"), k.at(0, 0.3D, 0), new Vec3(0, 0.05D, 0));
            k.sound("minecraft:entity.generic.eat", 0.3D, 1.5D);
        }
    }

    /** The overfed hands run warm; the flush layer shows it, so only the crackle. */
    private static void warmFists(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.campfire.crackle", 0.3D, 1.3D);
        }
        if (k.age() >= 12 || !k.every(2) || k.firstPersonActor()) {
            return;
        }
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading).multiply(0.4D);
        Vec3 front = heading.multiply(0.3D);
        CueKit.Brush heat = k.brush("adapt:ember", "minecraft:small_flame").tint(WARM);
        int points = k.count(2, k.envelope(3, 4));
        for (int i = 0; i < points; i++) {
            k.point(heat, k.at(0, -0.1D, 0).add(side).add(front), new Vec3(k.gauss(0.01D), 0.04D, k.gauss(0.01D)));
            k.point(heat, k.at(0, -0.1D, 0).subtract(side).add(front), new Vec3(k.gauss(0.01D), 0.04D, k.gauss(0.01D)));
        }
    }

    /**
     * The overfed hands run warm for the buff's length: for everyone but the owner looking through their own eyes, a
     * faint warm wisp rises and curls off each hand once a second.
     */
    private static void warmFlush(CueKit k) {
        if (k.firstPersonActor()) {
            return;
        }
        int phase = k.age() % 20;
        if (phase >= 14) {
            return;
        }
        double rise = Shells.ease((phase + 1.0D) / 12.0D);
        double fade = 0.35D * Math.min(Shells.ease((phase + 1.0D) / 3.0D), 1.0D - Shells.ease((phase - 10.0D) / 4.0D));
        Vec3 ahead = CueKit.flat(k.look()).normalize().multiply(0.15D);
        for (int hand = 0; hand < 2; hand++) {
            Vec3 side = k.handSide(hand == 0);
            Vec3 base = side.multiply(0.35D).add(ahead).add(0.0D, 0.7D, 0.0D);
            MeshArt.taper(k, hand, SkillMaterial.UNARMED.secondary().packed(), 0.02D, fade, base,
                    base.add(0.0D, 0.1D * rise, 0.0D), base.add(side.multiply(0.04D * rise)).add(0.0D, 0.18D * rise, 0.0D),
                    base.add(side.multiply(0.02D * rise)).add(ahead.multiply(-0.3D * rise)).add(0.0D, 0.25D * rise, 0.0D));
        }
    }

    /** A boosted bare-hand punch lands: a short warm-white ring at the contact point and a flicked linen scrap. */
    private static void warmKnuckle(CueKit k) {
        Vec3 hit = k.anchor();
        MotionArt.impact(k, 0, hit, 0.3D, 0, 6, SkillMaterial.UNARMED.primary().packed());
        double fly = (k.age() + 1.0D);
        Vec3 side = CueKit.side(k.heading());
        Vec3 scrap = HerbalismArt.fall(hit, side.multiply(0.05D).add(0.0D, 0.04D, 0.0D), fly, Double.NaN);
        double alpha = 0.9D * (1.0D - Shells.ease((k.age() - 4.0D) / 4.0D));
        if (alpha > 0.0D) {
            k.mesh(1, WorldMeshes.card(MeshArt.BAND, scrap, new double[]{0.02D, 0.02D}, new double[]{0.06D, -0.06D})
                    .axis(new Vec3(Math.cos(fly * 0.9D), 0.3D, Math.sin(fly * 0.9D))).tint(SkillMaterial.UNARMED.primary().packed())
                    .alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wool.hit", 0.3D, 1.2D);
        }
    }

    /**
     * Knockback taken on soil: a root drives into the ground behind the rear heel on the pushed side, and a linen wrap
     * tightens round that ankle outside the leg.
     */
    private static void plantedFeet(CueKit k) {
        HerbalismTendrils.brace(k);
        Vec3 side = CueKit.side(k.heading().multiply(-1.0D));
        double wrap = Shells.ease((k.age() + 1.0D) / 4.0D);
        k.mesh(2, WorldMeshes.arcBand(MeshArt.BAND, k.anchor().add(side.multiply(0.125D)).add(0.0D, 0.12D, 0.0D), 0.16D,
                        -0.0175D, 0.0175D, 0.0D, Math.toRadians(300.0D) * wrap).segments(20)
                .tint(SkillMaterial.UNARMED.primary().packed()).alpha(0.8D * Looks.strength(k, 1.0D, 3.0D)));
        if (k.at(2)) {
            k.sound("minecraft:block.wool.hit", 0.25D, 0.9D);
        }
    }

    /** The grazing animal is fed: a small green puff at its muzzle. */
    private static void grazeHeal(CueKit k) {
        if (k.at(0)) {
            k.scatter(pollen(k).tint(Rgb.of(0x78DC5A)), k.at(0, 0.2D, 0), 3, 0.12D, 0.03D);
            k.sound("minecraft:entity.generic.eat", 0.35D, 1.1D);
        }
    }
}
