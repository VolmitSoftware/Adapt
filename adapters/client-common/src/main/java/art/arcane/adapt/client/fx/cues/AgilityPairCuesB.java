package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues, Pick Brake's groove through Well-Fed Stride. */
final class AgilityPairCuesB {
    private static final Rgb FROST = new Rgb(200, 235, 255);

    private AgilityPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("pick_groove", 1, AgilityPairCuesB::pickGroove);
        cues.cue("pocket_handhold", 4, AgilityPairCuesB::pocketHandhold);
        cues.cue("quarry_land", 1, AgilityPairCuesB::quarryLand);
        cues.cue("quarry_legs", 1, AgilityPairCuesB::quarryLegs);
        cues.cue("quarry_mark", 1, AgilityPairCuesB::quarryMark);
        cues.cue("reach_arc", 6, AgilityPairCuesB::reachArc);
        cues.cue("return_fire", 4, AgilityPairCuesB::returnFire);
        cues.cue("rising_hew", 5, AgilityPairCuesB::risingHew);
        cues.cue("run_it_down", 1, AgilityPairCuesB::runItDown);
        cues.cue("rune_etch", 13, AgilityPairCuesB::runeEtch);
        cues.cue("runners_ration", 1, AgilityPairCuesB::runnersRation);
        cues.cue("running_dose", 1, AgilityPairCuesB::runningDose);
        cues.cue("running_pack", 1, AgilityPairCuesB::runningPack);
        cues.cue("saddle_drop", 5, AgilityPairCuesB::saddleDrop);
        cues.cue("sand_swim", 1, AgilityPairCuesB::sandSwim);
        cues.cue("scaffold_top", 1, AgilityPairCuesB::scaffoldTop);
        cues.cue("shadow_dash", 1, AgilityPairCuesB::shadowDash);
        cues.cue("shed_plating", 5, AgilityPairCuesB::shedPlating);
        cues.cue("shield_deflect", 1, AgilityPairCuesB::shieldDeflect);
        cues.cue("shield_roll", 1, AgilityPairCuesB::shieldRoll);
        cues.cue("sideways_smash", 1, AgilityPairCuesB::sidewaysSmash);
        cues.cue("skipping_stone", 1, AgilityPairCuesB::skippingStone);
        cues.cue("slick_slide", 1, AgilityPairCuesB::slickSlide);
        cues.cue("slide_tackle", 1, AgilityPairCuesB::slideTackle);
        cues.cue("sliding_draw", 1, AgilityPairCuesB::slidingDraw);
        cues.cue("sliding_tackle", 1, AgilityPairCuesB::slidingTackle);
        cues.cue("slipstream_pocket", 7, AgilityPairCuesB::slipstreamPocket);
        cues.cue("splitting_dash", 2, AgilityPairCuesB::splittingDash);
        cues.cue("springback_riposte", 1, AgilityPairCuesB::springbackRiposte);
        cues.cue("springback_rise", 1, AgilityPairCuesB::springbackRise);
        cues.cue("stasis_clock", 6, AgilityPairCuesB::stasisClock);
        cues.cue("stone_stride", 1, AgilityPairCuesB::stoneStride);
        cues.cue("studied_roll", 10, AgilityPairCuesB::studiedRoll);
        cues.cue("tailored_stride", 1, AgilityPairCuesB::tailoredStride);
        cues.cue("tuck_and_vanish", 1, AgilityPairCuesB::tuckAndVanish);
        cues.cue("wall_kick_off", 1, AgilityPairCuesB::wallKickOff);
        cues.cue("wall_spring_cut", 4, AgilityPairCuesB::wallSpringCut);
        cues.cue("wall_stasis", 11, AgilityPairCuesB::wallStasis);
        cues.cue("warded_reflexes", 1, AgilityPairCuesB::wardedReflexes);
        cues.cue("waterfall_latch", 1, AgilityPairCuesB::waterfallLatch);
        cues.cue("well_fed_stride", 1, AgilityPairCuesB::wellFedStride);
    }

    private static void pickGroove(CueKit k) {
        Vec3 toWall = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        Vec3 groove = k.at(0.0D, 1.0D, 0.0D).add(toWall.multiply(0.8D));
        double pitch = k.number("pitch", 1.0D);
        if (k.at(0)) {
            k.line(k.block(k.id("block", null)), groove.add(0.0D, 0.4D, 0.0D), groove.add(0.0D, -0.4D, 0.0D), 6, Vec3.ZERO);
            k.sound("minecraft:block.grindstone.use", 0.4D, pitch);
        }
    }

    private static void pocketHandhold(CueKit k) {
        CueKit.Brush block = CueMotifs.ground(k, "block", "scuff");
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.5D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.2D);
        }
    }

    private static void quarryLand(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("scuff"), k.anchor(), 0.25D, 14, 0.2D);
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.9D);
        }
    }

    private static void quarryLegs(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.step", 0.6D, 0.8D);
        }
    }

    private static void quarryMark(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 0.6D);
        }
    }

    private static void reachArc(CueKit k) {
        double radius = k.number("radius", 3.0D);
        Vec3 facing = Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F);
        double sweep = 30.0D + 100.0D * CueMotifs.easeOut(Math.min(1.0D, k.age() / 4.0D));
        if (k.age() <= 5) {
            k.arc(k.brush("speedline"), k.at(0.0D, -0.4D, 0.0D), facing, radius, sweep, 12, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.9D);
        }
    }

    private static void returnFire(CueKit k) {
        Vec3 motion = k.motion();
        k.point(k.brush("living_arrow_trail"), k.anchor(), motion.multiply(-0.1D));
    }

    private static void risingHew(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        if (k.age() <= 4) {
            double rise = 0.2D + 0.45D * k.age();
            k.line(k.brush("speedline"), k.at(0.0D, rise, 0.0D).add(side.multiply(-0.6D)), k.at(0.0D, rise, 0.0D).add(side.multiply(0.6D)), 6,
                    new Vec3(0.0D, 0.08D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.8D);
        }
        if (k.at(2) && k.flag("split")) {
            k.cone(k.brush("woodchip"), k.at(0.0D, 1.0D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 50.0D, 14, 0.15D, 0.35D);
            k.sound("minecraft:item.shield.break", 0.8D, 1.0D);
            k.sound("minecraft:block.wood.break", 0.6D, 0.8D);
        }
    }

    private static void runItDown(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.growl", 0.35D, 1.4D);
        }
    }

    private static void runeEtch(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("glyph"), k.at(0.0D, 0.03D, 0.0D), 0.8D, 8, 0.0D, 0.0D);
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.4D);
        }
        if (k.at(12)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
        }
    }

    private static void runnersRation(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.4D, 1.3D);
        }
    }

    private static void runningDose(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.drink", 0.4D, 1.3D);
        }
    }

    private static void runningPack(CueKit k) {
    }

    private static void saddleDrop(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("scuff"), k.anchor(), 0.5D, 14, 0.2D);
            k.sound("minecraft:entity.horse.saddle", 0.7D, 1.0D);
            k.sound("minecraft:entity.horse.angry", 0.4D, 1.2D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.horse.gallop", 0.6D, 1.0D);
        }
    }

    private static void sandSwim(CueKit k) {
        CueKit.Brush sand = CueMotifs.ground(k, "block", "sand_grain");
        if (k.at(0)) {
            k.sound("minecraft:block.sand.break", 0.5D, 0.9D);
        }
    }

    private static void scaffoldTop(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.scaffolding.place", 0.7D, 1.0D);
            k.sound("minecraft:block.bamboo.place", 0.4D, 1.4D);
        }
    }

    private static void shadowDash(CueKit k) {
        if (k.at(0)) {
            CueMotifs.silhouette(k, k.brush("shade"), k.anchor(), 14, Vec3.ZERO);
            k.sound("minecraft:entity.phantom.flap", 0.4D, 0.7D);
        }
    }

    private static void shedPlating(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
        if (k.at(0)) {
            for (int i = 0; i < 6; i++) {
                Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), i * 60.0D + k.random().nextDouble() * 20.0D);
                k.point(k.brush("steel_spark"), chest.add(out.multiply(0.35D)), out.multiply(0.25D).add(0.0D, 0.15D, 0.0D));
                k.point(k.brush("afterimage"), chest.add(out.multiply(0.35D)), out.multiply(0.1D));
            }
            k.sound("minecraft:entity.item.break", 0.6D, 1.2D);
        }
        if (k.at(4)) {
            k.sound("minecraft:item.armor.equip_chain", 0.5D, 1.4D);
        }
    }

    private static void shieldDeflect(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("steel_spark"), k.anchor(), 0.15D, 10, 0.25D, false);
            k.sound("minecraft:item.shield.block", 0.7D, 1.4D);
        }
    }

    private static void shieldRoll(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.4D, 1.6D);
        }
    }

    private static void sidewaysSmash(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.3D, 0.0D), side, 25.0D, 10, 0.25D, 0.45D);
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.3D, 0.0D), side.multiply(-1.0D), 25.0D, 10, 0.25D, 0.45D);
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.7D);
            k.sound("adapt:kinetics.anvil_thud", 0.4D, 1.2D);
        }
    }

    private static void skippingStone(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("minecraft:splash"), k.at(0.0D, 0.1D, 0.0D), 0.4D, 8, 0.15D, 0.12D);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.6D);
        }
    }

    private static void slickSlide(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        if (k.at(0)) {
            k.line(k.dust(FROST, 1.1F), k.at(0.0D, 0.03D, 0.0D).add(side.multiply(0.2D)),
                    k.at(0.0D, 0.03D, 0.0D).add(side.multiply(0.2D)).subtract(heading.multiply(0.8D)), 4, Vec3.ZERO);
            k.line(k.dust(FROST, 1.1F), k.at(0.0D, 0.03D, 0.0D).subtract(side.multiply(0.2D)),
                    k.at(0.0D, 0.03D, 0.0D).subtract(side.multiply(0.2D)).subtract(heading.multiply(0.8D)), 4, Vec3.ZERO);
        }
    }

    private static void slideTackle(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.2D, 0.0D), heading, 30.0D, 12, 0.2D, 0.4D);
            k.sound("minecraft:item.shield.block", 0.8D, 0.8D);
            k.sound("minecraft:entity.player.attack.knockback", 0.7D, 0.9D);
        }
    }

    private static void slidingDraw(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.disc(k.brush("gust"), k.anchor(), heading, 0.2D, 10, 0.12D, 0.08D);
            k.sound("minecraft:entity.arrow.shoot", 0.5D, 1.4D);
        }
    }

    private static void slidingTackle(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("dustwave"), k.anchor(), 0.3D, 14, 0.2D);
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.8D);
        }
    }

    private static void slipstreamPocket(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 0.35D, 1.6D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.ender_chest.close", 0.3D, 1.8D);
        }
    }

    private static void splittingDash(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(1)) {
            k.cone(k.brush("woodchip"), k.at(0.0D, 1.0D, 0.0D), heading, 40.0D, 8, 0.12D, 0.25D);
            k.sound("minecraft:item.axe.strip", 0.6D, 1.2D);
        }
    }

    private static void springbackRiposte(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.line(k.brush("minecraft:end_rod"), k.at(0.0D, 0.2D, 0.0D), k.at(0.0D, 1.6D, 0.0D).add(heading.multiply(0.4D)), 8,
                    new Vec3(0.0D, 0.05D, 0.0D));
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
        }
    }

    private static void springbackRise(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("gust"), k.anchor(), 0.3D, 12, 0.2D);
            k.sound("minecraft:entity.breeze.jump", 0.5D, 1.5D);
        }
    }

    private static void stasisClock(CueKit k) {
        if (k.every(4)) {
            k.ring(k.brush("clock_tick"), k.anchor(), 0.35D, 6, 0.0D, 0.0D);
        }
    }

    private static void stoneStride(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.5D, 1.2D);
        }
    }

    private static void studiedRoll(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.6D);
        }
        if (k.at(9)) {
            k.ring(k.brush("xp_glint"), k.at(0.0D, 0.2D, 0.0D), 0.25D, 10, 0.15D, 0.0D);
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.2D);
        }
    }

    private static void tailoredStride(CueKit k) {
        k.sound("minecraft:item.armor.equip_iron", 0.25D, 1.2D);
    }

    private static void tuckAndVanish(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("smoke_volume"), k.at(0.0D, 0.5D, 0.0D), 0.4D, 18, 0.1D, false);
            k.sound("minecraft:entity.illusioner.mirror_move", 0.5D, 1.3D);
        }
    }

    private static void wallKickOff(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            Vec3 wall = k.at(0.0D, 0.9D, 0.0D).subtract(heading.multiply(0.4D));
            k.disc(k.brush("gust"), wall, heading, 0.2D, 12, 0.2D, 0.05D);
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
    }

    private static void wallSpringCut(CueKit k) {
        Vec3 heading = k.heading();
        if (k.age() <= 3) {
            double swing = 70.0D - 45.0D * k.age();
            Vec3 blade = CueKit.turn(heading, swing);
            k.line(k.brush("speedline"), k.at(0.0D, 1.0D, 0.0D).add(blade.multiply(0.4D)), k.at(0.0D, 1.0D, 0.0D).add(blade.multiply(1.6D)),
                    5, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.3D);
        }
    }

    private static void wallStasis(CueKit k) {
        double radius = 0.4D + 2.2D * CueMotifs.easeOut(Math.min(1.0D, k.age() / 6.0D));
        if (k.every(3) && k.age() <= 9) {
            k.ring(k.brush("chrono_ring"), k.at(0.0D, 1.0D, 0.0D), radius, 12, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.4D, 1.6D);
            k.sound("minecraft:block.note_block.hat", 0.5D, 0.6D);
        }
    }

    private static void wardedReflexes(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("xp_glint"), k.at(0.0D, 1.0D, 0.0D), 0.7D, 10, 0.0D, false);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
        }
    }

    private static void waterfallLatch(CueKit k) {
        Vec3 normal = k.vector("normal", k.heading().multiply(-1.0D));
        Vec3 contact = k.at(0.0D, 1.0D, 0.0D).subtract(normal.multiply(0.35D));
        if (k.at(0)) {
            k.disc(k.brush("minecraft:splash"), contact, normal, 0.3D, 12, 0.15D, 0.1D);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.4D);
        }
    }

    private static void wellFedStride(CueKit k) {
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.burp"), k.anchor(), 0.2D, 1.4D);
        }
    }
}
