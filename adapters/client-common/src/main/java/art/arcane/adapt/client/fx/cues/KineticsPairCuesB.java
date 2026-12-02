package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues, Pack Launch's landing through Water Skim. */
final class KineticsPairCuesB {
    private static final Rgb SAND = new Rgb(214, 196, 140);
    private static final Rgb SHADOW = new Rgb(30, 24, 44);
    private static final Rgb RUNE = new Rgb(176, 132, 255);
    private static final Rgb STEEL = new Rgb(214, 222, 232);
    private static final Rgb PLATE = new Rgb(176, 182, 192);
    private static final Rgb GASH = new Rgb(34, 32, 38);
    private static final Rgb BOLT = new Rgb(190, 215, 255);

    private KineticsPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("pack_land", 1, KineticsPairCuesB::packLand);
        cues.cue("pack_launch", 1, KineticsPairCuesB::packLaunch);
        cues.cue("phase_lunge", 3, KineticsPairCuesB::phaseLunge);
        cues.cue("pinned_stride", 1, KineticsPairCuesB::pinnedStride);
        cues.cue("quake_shell", 1, KineticsPairCuesB::quakeShell);
        cues.cue("quiver_quake", 8, KineticsPairCuesB::quiverQuake);
        cues.cue("rune_shatter", 7, KineticsPairCuesB::runeShatter);
        cues.cue("running_edge", 1, KineticsPairCuesB::runningEdge);
        cues.cue("running_wound", 20, KineticsPairCuesB::runningWound);
        cues.cue("sandbag_brace", 1, KineticsPairCuesB::sandbagBrace);
        cues.cue("scrap_smash", 3, KineticsPairCuesB::scrapSmash);
        cues.cue("seed_land", 1, KineticsPairCuesB::seedLand);
        cues.cue("seeding_smash", 11, KineticsPairCuesB::seedingSmash);
        cues.cue("seeding_sprout", 7, KineticsPairCuesB::seedingSprout);
        cues.cue("seismic_echo", 13, KineticsPairCuesB::seismicEcho);
        cues.cue("shadow_drop", 20, KineticsPairCuesB::shadowDrop);
        cues.cue("shield_comet", 1, KineticsPairCuesB::shieldComet);
        cues.cue("shield_glance", 6, KineticsPairCuesB::shieldGlance);
        cues.cue("shrapnel", 1, KineticsPairCuesB::shrapnel);
        cues.cue("small_fists", 1, KineticsPairCuesB::smallFists);
        cues.cue("spear_chisel", 1, KineticsPairCuesB::spearChisel);
        cues.cue("splitting_smash", 9, KineticsPairCuesB::splittingSmash);
        cues.cue("stepping_hop", 1, KineticsPairCuesB::steppingHop);
        cues.cue("stone_frame", 1, KineticsPairCuesB::stoneFrame);
        cues.cue("sunder_notch", 4, KineticsPairCuesB::sunderNotch);
        cues.cue("sweep_lunge", 5, KineticsPairCuesB::sweepLunge);
        cues.cue("thunder_smash", 6, KineticsPairCuesB::thunderSmash);
        cues.cue("timber_quake", 1, KineticsPairCuesB::timberQuake);
        cues.cue("time_pin", 12, KineticsPairCuesB::timePin);
        cues.cue("time_shatter", 1, KineticsPairCuesB::timeShatter);
        cues.cue("tipped_spear", 1, KineticsPairCuesB::tippedSpear);
        cues.cue("titan_hurl", 8, KineticsPairCuesB::titanHurl);
        cues.cue("wall_plant_smash", 1, KineticsPairCuesB::wallPlantSmash);
        cues.cue("wall_scuff", 1, KineticsPairCuesB::wallScuff);
        cues.cue("wall_shove", 1, KineticsPairCuesB::wallShove);
        cues.cue("water_skim", 1, KineticsPairCuesB::waterSkim);
    }

    private static void packLand(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("dustwave"), k.anchor(), 0.25D, 12, 0.2D);
            k.sound("minecraft:entity.wolf.step", 0.6D, 0.8D);
        }
    }

    private static void packLaunch(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("gust"), k.anchor(), 0.25D, 10, 0.18D);
            k.sound("minecraft:entity.wolf.ambient", 0.4D, 1.4D);
        }
    }

    private static void phaseLunge(CueKit k) {
        Vec3 offset = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 axis = offset.lengthSquared() < 1.0E-6D ? k.heading() : offset.normalize();
        Vec3 far = k.anchor().add(offset);
        if (k.at(0)) {
            k.disc(k.brush("tear_edge"), k.anchor(), axis, 0.6D, 14, -0.05D, 0.0D);
            k.sound("adapt:agility.phase_through", 0.7D, 0.9D);
        }
        if (k.at(2)) {
            k.disc(k.brush("tear_edge"), far, axis, 0.6D, 14, 0.06D, 0.0D);
        }
    }

    private static void pinnedStride(CueKit k) {
        Vec3 back = k.heading().multiply(-1.0D);
        if (k.at(0)) {
            k.line(k.dust(new Rgb(90, 80, 70), 1.1F), k.anchor(), k.anchor().add(back.multiply(0.7D)), 4, Vec3.ZERO);
            k.sound("minecraft:block.chain.step", 0.4D, 0.7D);
        }
    }

    private static void quakeShell(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 1.4D);
        }
    }

    private static void quiverQuake(CueKit k) {
        double radius = k.number("radius", 3.0D);
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.7D, 0.9D);
            k.sound("minecraft:entity.arrow.shoot", 0.6D, 0.6D);
        }
        if (k.during(0, 8) && k.every(2)) {
            double reach = radius * CueMotifs.easeOut(k.age() / 8.0D);
            k.ring(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), reach, (int) Math.min(36, 10 + radius * 4), 0.03D, 0.05D);
        }
    }

    /**
     * Enchant Breaker: each stripped enchantment tears loose in turn from a different side of the target, leaving a
     * cracked rune line on its surface as the glyph is flung off with a spray of lapis.
     */
    private static void runeShatter(CueKit k) {
        int pieces = Math.max(1, Math.min(4, k.integer("pieces", 1)));
        double half = Math.max(0.4D, k.number("height", 1.8D) * 0.5D);
        for (int piece = 0; piece < pieces; piece++) {
            if (!k.at(piece * 2)) {
                continue;
            }
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 20.0D + piece * 137.5D);
            Vec3 across = CueKit.side(out);
            double lift = pieces == 1 ? 0.2D * half : half * (0.6D - 1.0D * piece / (pieces - 1));
            Vec3 spot = k.anchor().add(out.multiply(0.4D)).add(0.0D, lift, 0.0D);
            k.line(k.brush("rune_line").tint(RUNE), spot.subtract(across.multiply(0.25D)), spot.add(across.multiply(0.25D)), 3, Vec3.ZERO);
            k.point(k.brush("glyph").tint(RUNE), spot, out.multiply(0.22D).add(0.0D, 0.1D, 0.0D));
            k.cone(k.brush("lapis_mote"), spot, out.add(0.0D, 0.3D, 0.0D), 30.0D, 4, 0.1D, 0.3D);
            k.sound(Id.minecraft("block.amethyst_cluster.break"), spot, 0.6D, 1.0D + 0.15D * piece);
        }
    }

    private static void runningEdge(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("rune_line"), k.anchor(), heading.add(0.0D, 0.5D, 0.0D), 45.0D, 10, 0.12D, 0.25D);
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.8D);
        }
    }

    private static void runningWound(CueKit k) {
        if (k.every(4)) {
            k.point(k.brush("blood_drop"), k.at(k.gauss(0.2D), 0.9D + k.gauss(0.3D), k.gauss(0.2D)), new Vec3(0.0D, -0.05D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.4D, 1.3D);
        }
    }

    private static void sandbagBrace(CueKit k) {
        if (k.at(0)) {
            k.ring(k.dust(SAND, 1.4F), k.at(0.0D, 0.1D, 0.0D), 0.5D, 14, -0.04D, 0.03D);
            k.sound("minecraft:block.sand.place", 0.7D, 0.7D);
        }
    }

    /**
     * Scrap Smash: the struck plate pops loose in a ring on the side the blow came from, then its pieces fan out of the
     * far side, up and away from the blow.
     */
    private static void scrapSmash(CueKit k) {
        Vec3 away = k.heading();
        if (k.at(0)) {
            k.point(k.brush("impact_ring").tint(STEEL), k.anchor().subtract(away.multiply(0.4D)), Vec3.ZERO);
            k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.6D);
            k.sound("minecraft:entity.item.break", 0.7D, 0.8D);
        }
        if (k.at(1)) {
            Vec3 out = away.add(0.0D, 0.45D, 0.0D);
            k.cone(k.brush("rock_chip").tint(PLATE), k.anchor(), out, 32.0D, 14, 0.25D, 0.5D);
            k.cone(k.block(Id.minecraft("iron_block")), k.anchor(), out, 35.0D, 10, 0.15D, 0.35D);
            k.cone(k.brush("steel_spark"), k.anchor(), out, 45.0D, 12, 0.3D, 0.6D);
            k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
        }
    }

    private static void seedLand(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.crop.plant", 0.5D, 1.2D);
        }
    }

    private static void seedingSmash(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.grass.break", 0.7D, 0.7D);
        }
        if (k.age() <= 10 && k.every(2)) {
            double reach = 0.5D + 0.35D * k.age();
            k.ring(k.brush("sprout"), k.at(0.0D, -0.9D, 0.0D), reach, 10 + k.age() * 2, 0.0D, 0.06D);
        }
    }

    private static void seedingSprout(CueKit k) {
        if (k.at(6)) {
            k.sound("minecraft:block.grass.place", 0.3D, 1.5D);
        }
    }

    private static void seismicEcho(CueKit k) {
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.6D, 0.6D);
        }
        if (k.every(4) && k.age() <= 12) {
            double reach = 1.0D + 0.6D * k.age();
            k.ring(k.brush("dustwave"), k.at(0.0D, 0.05D, 0.0D), reach, 24, 0.02D, 0.0D);
            k.sound("minecraft:block.sculk_sensor.clicking", 0.3D, 0.6D + 0.1D * k.age());
        }
    }

    private static void shadowDrop(CueKit k) {
        double strength = k.envelope(3, 6);
        if (k.every(6)) {
            k.ring(k.dust(SHADOW, 1.3F), k.at(0.0D, 0.05D, 0.0D), 0.6D, (int) Math.round(8 * strength), 0.0D, 0.0D);
        }
    }

    private static void shieldComet(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.3D, 0.0D), heading, 30.0D, 16, 0.25D, 0.5D);
            k.sound("minecraft:item.shield.block", 0.9D, 0.6D);
            k.sound("adapt:kinetics.anvil_thud", 0.7D, 0.8D);
        }
    }

    private static void shieldGlance(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), k.anchor(), k.motion().lengthSquared() > 1.0E-6D ? k.motion().multiply(-1.0D) : Vec3.UP, 50.0D, 8,
                    0.15D, 0.3D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.6D);
        }
    }

    /**
     * Shrapnel Smash: a dust ring kicks open square to the throw and chips of the thrown block tear off down its line
     * behind a short streak.
     */
    private static void shrapnel(CueKit k) {
        Vec3 given = k.vector("direction", k.heading());
        Vec3 aim = given.lengthSquared() > 1.0E-6D ? given.normalize() : k.heading();
        double reach = Math.max(1.0D, Math.min(2.6D, k.number("distance", 2.6D)));
        if (k.at(0)) {
            Vec3 mouth = k.anchor().add(aim.multiply(0.6D));
            k.disc(k.brush("dustwave"), mouth, aim, 0.35D, 8, 0.08D, 0.04D);
            k.cone(CueMotifs.ground(k, "block", "rock_chip"), mouth, aim, 18.0D, 12, 0.3D, 0.7D);
            k.line(k.brush("speedline"), mouth, k.anchor().add(aim.multiply(reach)), 6, aim.multiply(0.15D));
            k.sound("minecraft:block.stone.break", 0.7D, 1.2D);
            k.sound("minecraft:entity.snowball.throw", 0.5D, 0.6D);
        }
    }

    private static void smallFists(CueKit k) {
    }

    private static void spearChisel(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("rock_chip"), k.anchor(), Vec3.UP, 60.0D, 5, 0.08D, 0.18D);
            k.sound("minecraft:block.stone.hit", 0.7D, 1.4D);
            k.sound("minecraft:item.trident.hit", 0.4D, 1.6D);
        }
    }

    private static void splittingSmash(CueKit k) {
        Vec3 reach = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        double t = Math.min(1.0D, (k.age() + 1) / 8.0D);
        if (k.age() <= 8) {
            Vec3 head = k.anchor().add(reach.multiply(t));
            k.line(k.dust(new Rgb(50, 40, 34), 1.4F), k.at(0.0D, 0.03D, 0.0D), head.add(0.0D, 0.03D, 0.0D), 3 + k.age(), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.7D, 0.8D);
            k.sound("minecraft:block.deepslate.break", 0.6D, 0.7D);
        }
    }

    private static void steppingHop(CueKit k) {
        if (k.at(0)) {
            k.sound("adapt:architect.foundation_place", 0.4D, 1.4D);
        }
    }

    private static void stoneFrame(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.6D, 0.8D);
        }
    }

    /**
     * Pinning Sunder: the axe bites a dark notch into the side facing the attacker, one stroke down and one back up,
     * and steel chips drop from its point.
     */
    private static void sunderNotch(CueKit k) {
        Vec3 thrust = k.heading();
        Vec3 side = CueKit.side(thrust);
        Vec3 point = k.anchor().subtract(thrust.multiply(0.4D)).add(0.0D, -0.2D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.axe.scrape", 0.6D, 1.2D);
        }
        if (k.age() <= 3) {
            boolean down = k.age() <= 1;
            Vec3 lip = point.add(side.multiply(down ? -0.3D : 0.3D)).add(0.0D, 0.5D, 0.0D);
            double from = (k.age() % 2) / 2.0D;
            Vec3 start = down ? lip.add(point.subtract(lip).multiply(from)) : point.add(lip.subtract(point).multiply(from));
            Vec3 end = down ? lip.add(point.subtract(lip).multiply(from + 0.5D)) : point.add(lip.subtract(point).multiply(from + 0.5D));
            k.line(k.dust(GASH, 0.9F), start, end, 5, Vec3.ZERO);
        }
        if (k.at(1)) {
            k.cone(k.brush("rock_chip").tint(PLATE), point, thrust.multiply(-0.5D).add(0.0D, 0.2D, 0.0D), 40.0D, 6, 0.1D, 0.25D);
        }
        if (k.at(2)) {
            k.cone(k.brush("steel_spark"), point, thrust.multiply(-0.4D).add(0.0D, -1.0D, 0.0D), 30.0D, 8, 0.1D, 0.3D);
            k.sound("minecraft:block.anvil.place", 0.3D, 1.6D);
        }
    }

    private static void sweepLunge(CueKit k) {
        double reach = k.number("radius", 3.0D);
        Vec3 heading = k.heading();
        if (k.age() <= 4) {
            double swing = -80.0D + 40.0D * k.age();
            Vec3 blade = CueKit.turn(heading, swing);
            k.line(k.brush("speedline"), k.at(0.0D, 1.0D, 0.0D).add(blade.multiply(0.5D)), k.at(0.0D, 1.0D, 0.0D).add(blade.multiply(reach)),
                    6, blade.multiply(-0.05D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 1.0D);
        }
    }

    /**
     * Thunder Smash: a solid jagged bolt drops onto the target from above, then its current crawls out along the wet
     * ground in forked fingers and steam lifts from where it struck.
     */
    private static void thunderSmash(CueKit k) {
        CueKit.Brush bolt = k.brush("shock_arc").tint(BOLT);
        Vec3 ground = k.at(0.0D, 0.08D, 0.0D);
        if (k.at(0)) {
            Vec3 last = k.at(0.0D, 7.0D, 0.0D);
            for (int fork = 1; fork <= 7; fork++) {
                double sway = 0.6D * (1.0D - fork / 7.0D);
                Vec3 next = k.at(k.gauss(sway), 7.0D - fork, k.gauss(sway));
                k.line(bolt, last, next, 14, Vec3.ZERO);
                last = next;
            }
            k.sound("minecraft:entity.lightning_bolt.thunder", 0.5D, 1.4D);
        }
        if (k.during(1, 5)) {
            double phase = Math.floorMod((long) Math.floor(k.anchor().x() * 37.0D + k.anchor().z() * 17.0D), 72L);
            for (int finger = 0; finger < 5; finger++) {
                Vec3 spoke = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), phase + finger * 72.0D);
                Vec3 across = CueKit.side(spoke);
                Vec3 from = ground.add(spoke.multiply(0.5D * (k.age() - 1))).add(across.multiply(k.gauss(0.12D)));
                Vec3 to = ground.add(spoke.multiply(0.5D * k.age())).add(across.multiply(k.gauss(0.18D)));
                k.line(bolt, from, to, 6, Vec3.ZERO);
            }
        }
        if (k.at(2)) {
            k.cone(k.brush("gust"), ground, Vec3.UP, 35.0D, 5, 0.03D, 0.08D);
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.4D);
        }
    }

    private static void timberQuake(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.8D, 0.6D);
            k.sound("adapt:kinetics.anvil_thud", 0.5D, 0.9D);
        }
    }

    private static void timePin(CueKit k) {
        if (k.every(6)) {
            k.ring(k.brush("clock_tick"), k.anchor(), 0.7D, 8, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.4D, 1.8D);
        }
    }

    private static void timeShatter(CueKit k) {
        int cracks = Math.max(1, Math.min(8, k.integer("cracks", 1)));
        if (k.at(0)) {
            CueMotifs.star(k, k.brush("chrono_ring"), k.anchor(), k.heading(), 3 + cracks, 0.6D, 3);
            k.sound("minecraft:block.glass.break", 0.7D, 1.4D);
            k.sound("minecraft:block.bell.use", 0.4D, 1.6D);
        }
    }

    private static void tippedSpear(CueKit k) {
        Rgb tint = k.color("tint", new Rgb(150, 100, 220));
        if (k.at(0)) {
            k.cone(k.dust(tint, 1.3F), k.anchor(), k.heading(), 50.0D, 14, 0.12D, 0.3D);
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.4D);
        }
    }

    private static void titanHurl(CueKit k) {
        if (k.during(0, 8)) {
            k.point(k.brush("gust"), k.at(0.0D, 0.6D, 0.0D), k.motion().multiply(-0.2D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.6D);
            k.sound("minecraft:entity.iron_golem.attack", 0.4D, 0.8D);
        }
    }

    private static void wallPlantSmash(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.6D, 0.0D), Vec3.UP, 40.0D, 8, 0.1D, 0.25D);
            k.sound("adapt:agility.wall_kick", 0.7D, 0.8D);
        }
    }

    private static void wallScuff(CueKit k) {
        Vec3 into = k.heading();
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(new Rgb(60, 55, 50), 1.0F), k.anchor().add(into.multiply(0.4D)), into.multiply(-1.0D), 5, 0.4D, 3);
            k.sound("minecraft:block.stone.hit", 0.6D, 0.8D);
        }
    }

    private static void wallShove(CueKit k) {
        Vec3 into = k.heading();
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(new Rgb(50, 46, 42), 1.2F), k.anchor().add(into.multiply(0.4D)), into.multiply(-1.0D), 7, 0.6D, 4);
            k.sound("adapt:kinetics.anvil_thud", 0.7D, 1.0D);
            k.sound("minecraft:block.stone.break", 0.5D, 0.7D);
        }
    }

    private static void waterSkim(CueKit k) {
    }
}
