package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Herbalism's secondary cues: pops, ticks, fails and side effects that used to be tinted vanilla particles. */
final class HerbalismHitCues {
    private static final Rgb WILT = Rgb.of(0x7A5A2A);
    private static final Rgb AMBER = Rgb.of(0xD28C28);
    private static final Rgb FLUFF = Rgb.of(0xF4F4EC);
    private static final Rgb CAP_RED = Rgb.of(0xB8322A);
    private static final Rgb CAP_BROWN = Rgb.of(0x9A6A44);
    private static final Rgb STEEP = Rgb.of(0xA05AC8);
    private static final Rgb THORN = Rgb.of(0x3A5A20);
    private static final Rgb DIAMOND = Rgb.of(0x6CE6E8);
    private static final Rgb EMERALD = Rgb.of(0x3CD070);
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb WARM = Rgb.of(0xF08A3A);
    /** Farthest the compost cascade's rings reach from the composter's centre, in blocks. */
    private static final double CASCADE_REACH = 1.5D;

    private HerbalismHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pollinate", 1, (CueKit k) -> {
        });
        cues.cue("bee_pulse", 1, (CueKit k) -> {
        });
        cues.cue("cascade_ring", 16, HerbalismHitCues::cascadeRing);
        cues.cue("compost_ready", 10, HerbalismHitCues::compostReady);
        cues.cue("leaf_compost", 1, (CueKit k) -> {
        });
        cues.cue("valuable", 16, HerbalismHitCues::valuable);
        cues.cue("first_craft", 22, HerbalismHitCues::firstCraft);
        cues.cue("catch_pluck", 1, (CueKit k) -> {
        });
        cues.cue("pocket_full", 10, HerbalismHitCues::pocketFull);
        cues.cue("hunger_guard", 6, HerbalismHitCues::hungerGuard);
        cues.cue("hunger_break", 8, HerbalismHitCues::hungerBreak);
        cues.cue("seed_land", 1, (CueKit k) -> {
        });
        cues.cue("bloom_front", 6, HerbalismHitCues::bloomFront);
        cues.cue("bloom_settle", 14, HerbalismHitCues::bloomSettle);
        cues.cue("bloom_fail", 10, HerbalismHitCues::bloomFail);
        cues.cue("bloom_charge", 14, HerbalismHitCues::bloomCharge);
        cues.cue("cave_ripen", 1, (CueKit k) -> {
        });
        cues.cue("drift_lift", 2, HerbalismHitCues::driftLift);
        cues.cue("spring_coil", 12, HerbalismHitCues::springCoil);
        cues.cue("breath_refill", 1, (CueKit k) -> {
        });
        cues.cue("vine_drape", 1, HerbalismHitCues::vineDrape);
        cues.cue("lore_glean", 10, HerbalismHitCues::loreGlean);
        cues.cue("sidestep_scuff", 8, HerbalismHitCues::sidestepScuff);
        cues.cue("melon_split", 2, HerbalismHitCues::melonSplit);
        cues.cue("canopy_shake", 10, HerbalismHitCues::canopyShake);
        cues.cue("planted_grip", 8, HerbalismHitCues::plantedGrip);
        cues.cue("stance_brace", 6, HerbalismHitCues::stanceBrace);
        cues.cue("breakfast_dash", 2, HerbalismHitCues::breakfastDash);
        cues.cue("arrow_pulse", 2, HerbalismHitCues::arrowPulse);
        cues.cue("supper_heal", 10, HerbalismHitCues::supperHeal);
        cues.cue("till_scrape", 1, HerbalismHitCues::tillScrape);
        cues.cue("cloud_pulse", 2, HerbalismHitCues::cloudPulse);
        cues.cue("steep_swirl", 12, HerbalismHitCues::steepSwirl);
        cues.cue("vine_snare", 10, HerbalismHitCues::vineSnare);
        cues.cue("thorn_prick", 8, HerbalismHitCues::thornPrick);
        cues.cue("warm_fists", 14, HerbalismHitCues::warmFists);
        cues.cue("graze_heal", 2, HerbalismHitCues::grazeHeal);
        cues.cue("seed_sow", 1, HerbalismHitCues::seedSow);
    }

    private static CueKit.Brush sprout(CueKit k) {
        return k.brush("adapt:sprout", "minecraft:happy_villager");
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
        if (k.age() <= 12 && k.age() % 3 == 0) {
            int ring = k.age() / 3;
            double r = 0.5D + (reach - 0.5D) * ring / 4.0D;
            k.ring(sprout(k), k.at(0, 0.55D, 0), r, 6, 0.01D, 0.03D);
            k.sound("minecraft:block.note_block.hat", 0.3D, 1.1D + ring * 0.12D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.composter.fill", 0.8D, 1.25D);
        }
    }

    /** The full bin pushes a sprout stalk up out of its mouth that opens into a crown. */
    private static void compostReady(CueKit k) {
        if (k.age() < 8 && k.every(2)) {
            k.point(sprout(k), k.at(0, 0.5D + 0.15D * k.age(), 0), new Vec3(0, 0.02D, 0));
        }
        if (k.at(8)) {
            k.ring(sprout(k), k.at(0, 1.7D, 0), 0.2D, 8, 0.14D, 0.04D);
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
        if (k.age() < rise) {
            k.spiral(glint, k.at(0, 0.2D + 0.12D * k.age(), 0), Vec3.UP, 0.3D, 0.01D, 0.0D, 1, k.age() * 55.0D, 0.0D, 0.0D);
        }
        if (k.at(rise)) {
            k.sphere(glint, k.at(0, 0.3D + 0.12D * rise, 0), 0.15D, diamond ? 10 : 6, 0.08D, false);
            if (diamond) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 2.0D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_cluster.break", 0.5D, 1.7D);
        }
    }

    /** A first craft of a herbal recipe grows its own material round the crafter, then a halo closes overhead. */
    private static void firstCraft(CueKit k) {
        int kind = k.integer("kind", 0);
        if (kind == 0) {
            if (k.at(0)) {
                CueMotifs.star(k, k.brush("adapt:web_strand", "minecraft:end_rod"), k.at(0, 0.2D, 0), Vec3.UP, 8, 1.3D, 5);
                k.sound("minecraft:block.wool.break", 0.6D, 1.2D);
            }
        } else if (kind == 1 || kind == 2) {
            Rgb cap = kind == 1 ? CAP_RED : CAP_BROWN;
            if (k.at(0)) {
                k.ring(spore(k).tint(cap), k.at(0, -0.9D, 0), 0.7D, 12, 0.02D, 0.06D);
                k.sound("minecraft:block.fungus.place", 0.6D, kind == 1 ? 0.9D : 0.8D);
            }
        } else {
            if (k.at(0)) {
                k.ring(sprout(k), k.at(0, -0.95D, 0), 0.7D, 12, 0.02D, 0.05D);
                k.sound("minecraft:block.grass.break", 0.6D, 1.0D);
            }
            if (k.at(3)) {
                k.cone(leaf(k), k.at(0, -0.9D, 0), Vec3.UP, 30.0D, 6, 0.1D, 0.18D);
            }
        }
        if (k.at(12)) {
            k.ring(k.brush("adapt:xp_glint", "minecraft:end_rod"), k.at(0, 1.3D, 0), 0.5D, 12, -0.02D, 0.0D);
            k.sound("minecraft:entity.player.levelup", 0.4D, 1.5D);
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

    /** Food takes the hit: a shield knock and amber crumbs shaken loose at the feet. */
    private static void hungerGuard(CueKit k) {
        int intensity = Math.max(2, k.integer("intensity", 4));
        if (k.at(2)) {
            k.scatter(k.dust(AMBER, 1.0F), k.at(0, -0.85D, 0), k.count(Math.min(6, intensity)), 0.3D, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.5D, 0.9D);
            k.sound("minecraft:block.grass.break", 0.4D, 0.7D);
        }
    }

    /** The shell gives: wilted leaves drop round the feet and a stale puff follows. */
    private static void hungerBreak(CueKit k) {
        if (k.at(0)) {
            k.ring(leaf(k).tint(WILT), k.at(0, -0.8D, 0), 0.6D, 8, 0.02D, -0.03D);
            k.sound("minecraft:block.note_block.bass", 0.4D, 0.6D);
            k.sound("minecraft:item.shield.block", 0.3D, 0.5D);
        }
        if (k.at(4)) {
            k.cone(k.brush("adapt:smoke_volume", "minecraft:smoke"), k.at(0, -0.8D, 0), Vec3.UP, 30.0D, 2, 0.01D, 0.03D);
        }
    }

    /** At the creeping edge a few small caps push up through the new mycelium. */
    private static void bloomFront(CueKit k) {
        if (k.at(0)) {
            k.ring(spore(k), k.at(0, 0.02D, 0), 0.3D, 8, 0.05D, 0.0D);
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
            k.sound("minecraft:entity.enderman.ambient", 0.3D, 0.7D);
            k.sound("minecraft:block.fungus.place", 0.35D, 0.9D);
        }
    }

    /** The bloom will not take: a few spores droop and sink back into the block. */
    private static void bloomFail(CueKit k) {
        if (k.at(0)) {
            k.arc(spore(k).tint(WILT), k.at(0, 0.3D, 0), k.heading(), 0.3D, 140.0D, 5, 0.0D, -0.04D);
            k.sound("minecraft:block.note_block.bass", 0.5D, k.number("pitch", 0.75D));
        }
        if (k.at(5)) {
            k.scatter(k.dust(WILT, 0.7F), k.at(0, -0.1D, 0), 2, 0.15D, 0.0D);
        }
    }

    /** Spores wind inward to the bloom's seed point, then the bloom fires upward. */
    private static void bloomCharge(CueKit k) {
        if (k.age() < 9 && k.every(2)) {
            k.spiral(spore(k), k.at(0, 0.1D, 0), Vec3.UP, 1.2D - 0.12D * k.age(), 0.01D, 0.0D, 4, k.age() * 40.0D, 0.0D, -0.05D);
        }
        if (k.at(9)) {
            k.cone(spore(k), k.anchor(), Vec3.UP, 25.0D, k.count(10), 0.12D, 0.3D);
            k.sound("minecraft:entity.enderman.ambient", 0.45D, 0.55D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fungus.place", 0.4D, 0.6D);
        }
    }

    /** Seed fluff lets go of the flower overhead. */
    private static void driftLift(CueKit k) {
        if (k.at(0)) {
            k.ring(pollen(k).tint(FLUFF), k.at(0, 2.2D, 0), 0.15D, 10, 0.08D, 0.04D);
            k.sound("minecraft:block.flowering_azalea.break", 0.4D, 1.6D);
        }
    }

    /** A shoot coils up the legs like a spring, and leaves skip out from the feet as it tightens. */
    private static void springCoil(CueKit k) {
        if (k.age() < 8) {
            k.spiral(sprout(k), k.at(0, 0.1D * k.age(), 0), Vec3.UP, 0.4D, 0.1D, 0.3D, 1, k.age() * 90.0D, 0.0D, 0.0D);
        }
        if (k.at(9)) {
            k.ring(leaf(k), k.at(0, 0.05D, 0), 0.3D, 8, 0.15D, 0.02D);
            k.sound("minecraft:block.grass.place", 0.5D, 1.4D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.big_dripleaf.tilt_down", 0.5D, 1.4D);
        }
    }

    /** Each vine grown under the climber is a block to see; only its placing sound. */
    private static void vineDrape(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.vine.place", 0.5D, 1.0D);
        }
    }

    /** Glyph motes lift off the harvested row once as the lesson is taken in. */
    private static void loreGlean(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:glyph", "minecraft:enchant"), k.at(0, 0.3D, 0), 0.6D, 6, -0.02D, 0.04D);
            k.sound("minecraft:block.enchantment_table.use", 0.3D, 1.6D);
        }
    }

    /** The dodge scores a scuff along the ground and kicks grass back the way you came. */
    private static void sidestepScuff(CueKit k) {
        Vec3 step = k.heading();
        if (k.at(0)) {
            k.line(k.brush("adapt:scuff", "minecraft:poof"), k.at(0, 0.03D, 0), k.at(0, 0.03D, 0).subtract(step.multiply(1.0D)), 5, Vec3.ZERO);
            k.cone(leaf(k), k.at(0, 0.1D, 0), step.multiply(-1.0D).add(0, 0.3D, 0), 30.0D, 4, 0.1D, 0.2D);
            k.sound("minecraft:block.grass.step", 0.6D, 1.2D);
        }
    }

    /** The fruit splits: rind chunks skid out flat. */
    private static void melonSplit(CueKit k) {
        if (k.at(0)) {
            k.ring(k.block(k.id("block", Id.minecraft("melon"))), k.at(0, -0.3D, 0), 0.3D, 6, 0.12D, 0.08D);
            k.sound("minecraft:block.wood.break", 0.4D, 1.3D);
        }
    }

    /** The canopy shakes: a short fall of leaves from across the crown. */
    private static void canopyShake(CueKit k) {
        if (k.every(3)) {
            for (int i = 0; i < 2; i++) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                double r = k.random().nextDouble() * 1.6D;
                k.point(leaf(k), k.at(Math.cos(angle) * r, k.gauss(0.3D), Math.sin(angle) * r), new Vec3(0, -0.05D, 0));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.azalea_leaves.break", 0.5D, 0.9D);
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

    /** The rooted feet dig in as the hit lands, throwing a little soil. */
    private static void stanceBrace(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:dirt_clod", "minecraft:composter"), k.at(0, 0.05D, 0), 0.4D, 6, 0.05D, 0.05D);
            k.sound("minecraft:block.rooted_dirt.place", 0.5D, 0.8D);
        }
    }

    /** The sprint breaks out: leaves kicked back off the heels. */
    private static void breakfastDash(CueKit k) {
        if (k.at(0)) {
            k.cone(leaf(k), k.at(0, 0.1D, 0), k.heading().multiply(-1.0D).add(0, 0.25D, 0), 25.0D, 6, 0.15D, 0.3D);
            k.sound("minecraft:entity.generic.eat", 0.4D, 1.4D);
            k.sound("minecraft:block.grass.step", 0.5D, 1.3D);
        }
    }

    /** Each growth pulse marks the seeded arrow's reach with one sprout ring. */
    private static void arrowPulse(CueKit k) {
        if (k.at(0)) {
            double reach = Math.max(1.0D, k.number("radius", 2.0D));
            k.ring(sprout(k), k.at(0, -0.55D, 0), reach, k.count(10), 0.0D, 0.03D);
        }
    }

    /** The pet's meal: a heart lifts free. */
    private static void supperHeal(CueKit k) {
        if (k.at(0)) {
            k.ring(leaf(k), k.at(0, -0.2D, 0), 0.35D, 4, 0.0D, 0.04D);
        }
        if (k.at(4)) {
            k.point(k.brush("minecraft:heart", "minecraft:heart"), k.at(0, 0.3D, 0), new Vec3(0, 0.05D, 0));
            k.sound("minecraft:entity.generic.eat", 0.3D, 1.5D);
        }
    }

    /** The shovel tills the cell; the tilled block shows it, so only the scrape. */
    private static void tillScrape(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shovel.flatten", 0.5D, 1.1D);
        }
    }

    /** Each cloud pulse rolls one low spore ring out over the bloom; the cloud field itself shows the area. */
    private static void cloudPulse(CueKit k) {
        if (k.at(0)) {
            double radius = Math.max(1.0D, k.number("radius", 3.0D));
            k.ring(spore(k).tint(k.color("tint", Rgb.of(0x6E8A3A))), k.at(0, -0.4D, 0), radius * 0.8D, k.count(10), 0.03D, 0.01D);
        }
    }

    /** The steeped meal steams off the top of the head. */
    private static void steepSwirl(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.4D);
        }
        if (k.at(6)) {
            k.scatter(k.brush("adapt:brewing/bubble_pop", "minecraft:bubble_pop").tint(STEEP), k.at(0, 1.2D, 0), 5, 0.2D, 0.02D);
        }
    }

    /** Vines snap tight round the mob's legs; the vine layer holds the wrap. */
    private static void vineSnare(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.5D, 0.7D);
        }
        if (k.at(4)) {
            k.ring(bark(k), k.at(0, 0.4D, 0), 0.3D, 6, 0.0D, 0.0D);
            k.sound("minecraft:block.vine.place", 0.5D, 0.8D);
        }
    }

    /** Thorns jab in from round the mob and a drop of blood beads off it. */
    private static void thornPrick(CueKit k) {
        if (k.at(0)) {
            k.ring(bark(k).tint(THORN), k.anchor(), 0.7D, 8, -0.12D, 0.0D);
            k.sound("minecraft:block.sweet_berry_bush.break", 0.5D, 1.3D);
        }
        if (k.at(3)) {
            k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor(), 3, 0.15D, 0.02D);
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

    /** The grazing animal is fed: a small green puff at its muzzle. */
    private static void grazeHeal(CueKit k) {
        if (k.at(0)) {
            k.sphere(pollen(k).tint(Rgb.of(0x78DC5A)), k.at(0, 0.2D, 0), 0.15D, 5, 0.05D, false);
            k.sound("minecraft:entity.generic.eat", 0.35D, 1.1D);
        }
    }
}
