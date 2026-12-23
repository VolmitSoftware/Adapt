package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Discovery's marks for finds, notes and the armour the world lends: ink strokes, tallies, grit and closing plates. */
final class DiscoveryFindCues {
    static final int MAX_TALLY = 5;
    private static final Id HEART_INK = Shells.texture("heart_ink");
    private static final Id STAR = Shells.texture("star");
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb STONE = Rgb.of(0x96AABE);
    private static final Rgb STEEL = Rgb.of(0xDCE6F2);
    private static final Rgb BRINE = Rgb.of(0x7CC3E3);

    private DiscoveryFindCues() {
    }

    static void register(CueSet cues) {
        cues.cue("armor_gleam", 5, DiscoveryFindCues::armorGleam);
        cues.cue("armor_motes", 8, DiscoveryFindCues::armorMotes);
        cues.cue("brush_miss", 1, DiscoveryFindCues::brushMiss);
        cues.cue("brush_start", 10, DiscoveryFindCues::brushStart);
        cues.cue("ground_truth", 6, DiscoveryFindCues::groundTruth);
        cues.cue("ink_slash", 3, DiscoveryFindCues::inkSlash);
        cues.cue("inked_heart", 10, DiscoveryFindCues::inkedHeart);
        cues.cue("luck_tally", 12, DiscoveryFindCues::luckTally);
        cues.cue("mend_droplets", 3, DiscoveryFindCues::mendDroplets);
        cues.cue("paw_print", 5, DiscoveryFindCues::pawPrint);
        cues.cue("polymath", 14, DiscoveryFindCues::polymath);
        cues.cue("unity", 10, DiscoveryFindCues::unity);
        cues.cue("world_armor", 14, DiscoveryFindCues::worldArmor);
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

    /** Motes of the lending material gather in a ring and close on the body. */
    static void armorMotes(CueKit k) {
        Rgb tint = k.color("tint", STONE);
        double share = TradeArt.eased(k);
        double strength = Looks.strength(k, 2.0D, 3.0D);
        plate(k, 0, k.at(0.0D, 0.3D + 0.8D * share, 0.0D), 1.0D - 0.5D * share, strength, tint);
        Id flake = k.id("flake", null);
        if (flake != null && k.during(0, 5) && k.every(2)) {
            k.point(k.brush(flake, Id.minecraft("white_ash")), k.at(k.gauss(0.4D), 0.8D + 0.2D * k.age(), k.gauss(0.4D)), Vec3.ZERO);
        }
    }

    /** An octagonal plate ring of the lending material closing on the body. */
    static void plate(CueKit k, int slot, Vec3 center, double half, double strength, Rgb tint) {
        TradeArt.frame(k, slot, TradeArt.BLUEPRINT, center, Vec3.UP, 8, half, 0.16D, 0.0D, strength, tint.packed());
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
        Vec3 edge = k.at(0.0D, 0.12D, 0.0D).add(heading.multiply(-0.25D));
        TradeArt.chipsOut(k, 0, edge, heading.add(0.0D, 0.5D, 0.0D), k.id("block", Id.minecraft("suspicious_sand")), TradeArt.Chips.thrown(3, 0.07D), k.age(), 10);
        if (k.at(2)) {
            k.point(k.brush("adapt:insight_mote", "minecraft:enchant"), k.at(0.0D, 0.2D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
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
        double size = 0.55D * (0.7D + 0.3D * Shells.ease((k.age() + 1.0D) / 3.0D));
        k.mesh(0, WorldMeshes.sprite(HEART_INK, k.at(0.0D, 1.9D, 0.0D), size, size).alpha(Looks.strength(k, 2.0D, 4.0D)));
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
        Vec3 heading = CueKit.flat(k.heading());
        double strength = Looks.strength(k, 2.0D, 5.0D);
        double lift = 0.3D * TradeArt.eased(k);
        for (int skill = 0; skill < skills; skill++) {
            double turn = skills == 1 ? 0.0D : (skill - (skills - 1) * 0.5D) * 22.0D;
            Vec3 at = k.at(0.0D, 0.75D + lift, 0.0D).add(CueKit.turn(heading, turn).multiply(0.5D));
            k.mesh(skill, WorldMeshes.sprite(STAR, at, 0.22D, 0.22D).tint(GOLD.packed()).alpha(strength));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.9D);
        }
    }

    /**
     * The shared experience: one brass glint drifts into the main hand and splits into three sparks in the colour of
     * the skill it fed.
     */
    static void unity(CueKit k) {
        Vec3 hand = DiscoveryArt.held(k);
        Vec3 start = hand.add(DiscoveryArt.facing(k).multiply(0.4D)).add(0.0D, -0.2D, 0.0D);
        double t = Shells.ease((k.age() + 1.0D) / 6.0D);
        DiscoveryArt.star(k, 0, start.add(hand.subtract(start).multiply(t)), 0.06D, DiscoveryArt.envelope(k.age(), 0, 2, 7, 2));
        if (k.at(5)) {
            CueKit.Brush spark = k.brush("adapt:insight_mote", "minecraft:end_rod").tint(sparkTint(k.id("skill", null)));
            Vec3 out = DiscoveryArt.facing(k);
            for (int i = 0; i < 3; i++) {
                k.point(spark, hand, CueKit.turn(out, 120.0D * i).add(0.0D, 0.3D, 0.0D).normalize().multiply(0.024D));
            }
        }
    }

    /** The accent of the fed skill's material, Discovery's cyan when the skill has none. */
    static Rgb sparkTint(Id skill) {
        if (skill == null) {
            return SkillMaterial.DISCOVERY_GLINT;
        }
        return SkillMaterial.find(skill).map(SkillMaterial::accent).orElse(SkillMaterial.DISCOVERY_GLINT);
    }

    /**
     * World Armor rises or drops: chips of the nearest wall or floor block break off it and fly to the shins and
     * shoulders, where they settle as thin curved plates of that block; when the armour drops the plates fly back.
     * In first person only the flight and the shin plates show, faded near the camera.
     */
    static void worldArmor(CueKit k) {
        Id block = k.id("block", Id.minecraft("stone"));
        Vec3 source = k.anchor().add(k.vector("from", new Vec3(0.0D, -0.02D, 0.0D)));
        boolean falling = k.flag("falling");
        boolean actor = k.firstPersonActor();
        int chips = Math.max(4, Math.min(6, (int) Math.round(k.number("armor", 16.0D) / 4.0D)));
        int seats = actor ? 2 : chips;
        Vec3 facing = DiscoveryArt.facing(k);
        Vec3 side = CueKit.side(facing);
        Id texture = TradeArt.blockTexture(block);
        for (int seat = 0; seat < seats; seat++) {
            Vec3 at = armorSeat(k.anchor(), side, seat);
            double flight = falling ? (k.age() - 2.0D) / 9.0D : (k.age() + 1.0D) / 9.0D;
            if (falling) {
                if (flight > 0.0D && flight <= 1.1D) {
                    TradeArt.chipTrail(k, 10 + seat, at, source, block, 1, flight, 0.0D);
                }
            } else if (flight <= 1.1D) {
                TradeArt.chipTrail(k, 10 + seat, source, at, block, 1, flight, 0.0D);
            }
            double plate = falling ? 1.0D - DiscoveryArt.span(k.age(), 0.0D, 3.0D) : DiscoveryArt.envelope(k.age(), 8, 1, 14, 3);
            double alpha = plate * (actor ? k.nearCamera(at) : 1.0D);
            if (alpha > 0.01D) {
                Vec3 bearing = at.subtract(k.anchor());
                double middle = Math.atan2(-bearing.z(), bearing.x());
                double half = Math.toRadians(25.0D);
                double skin = seat < 2 ? 0.3D : 0.54D;
                k.mesh(seat, WorldMeshes.arcBand(texture, new Vec3(k.anchor().x(), at.y() - 0.07D, k.anchor().z()), skin, 0.0D, 0.14D,
                        middle - half, middle + half).segments(4).repeat(0.25D).alpha(alpha));
            }
        }
        if (k.at(0)) {
            Id sound = k.id("sound", Id.minecraft(falling ? "block.stone.hit" : "block.stone.place"));
            k.sound(sound, k.anchor(), falling ? 0.4D : 0.5D, falling ? 0.9D : 0.8D);
        }
    }

    /** Seat {@code index} of the World Armor plates: the shins, then the shoulders, then the hips. */
    static Vec3 armorSeat(Vec3 feet, Vec3 side, int index) {
        double sign = (index & 1) == 0 ? 1.0D : -1.0D;
        return switch (index / 2) {
            case 0 -> feet.add(side.multiply(0.15D * sign)).add(0.0D, 0.35D, 0.0D);
            case 1 -> feet.add(side.multiply(0.3D * sign)).add(0.0D, 1.35D, 0.0D);
            default -> feet.add(side.multiply(0.25D * sign)).add(0.0D, 0.9D, 0.0D);
        };
    }

    /**
     * Ground Truth's duel begins: one steel glint climbs the flank facing the foe; in first person a pale-gold glint
     * slides up the edge of the held blade instead.
     */
    static void groundTruth(CueKit k) {
        double t = Shells.ease((k.age() + 1.0D) / 4.0D);
        double alpha = 1.0D - DiscoveryArt.span(k.age(), 4.0D, 6.0D);
        if (k.firstPersonActor()) {
            Vec3 hand = k.handView(true);
            CueKit.Camera camera = k.camera();
            if (hand != null && camera != null) {
                Vec3 at = hand.add(camera.up().multiply(0.3D * t));
                k.mesh(0, WorldMeshes.sprite(DiscoveryArt.STAR, at, 0.1D, 0.1D).tint(SkillMaterial.SWORDS_GOLD.packed()).alpha(alpha));
            }
        } else {
            Vec3 foe = k.entity("foe");
            Vec3 toward = foe == null ? DiscoveryArt.facing(k) : CueKit.flat(foe.subtract(k.anchor()));
            toward = toward.lengthSquared() < 1.0E-6D ? DiscoveryArt.facing(k) : toward.normalize();
            Vec3 at = k.anchor().add(toward.multiply(0.34D)).add(0.0D, 0.5D + 0.9D * t, 0.0D);
            k.mesh(0, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.025D, 0.025D}, new double[]{0.15D, -0.15D})
                    .axis(Vec3.UP).across(CueKit.side(toward)).tint(SkillMaterial.SWORDS_STEEL.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_iron", 0.4D, 1.2D);
        }
    }
}
