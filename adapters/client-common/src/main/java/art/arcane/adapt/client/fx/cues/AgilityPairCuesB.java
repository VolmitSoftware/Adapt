package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues, Pick Brake's groove through Well-Fed Stride. */
final class AgilityPairCuesB {
    private static final Rgb FROST = new Rgb(200, 235, 255);

    private AgilityPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("pick_groove", 14, AgilityPairCuesB::pickGroove);
        cues.cue("pocket_handhold", 10, AgilityPairCuesB::pocketHandhold);
        cues.cue("quarry_land", 8, AgilityPairCuesB::quarryLand);
        cues.cue("quarry_legs", 1, AgilityPairCuesB::quarryLegs);
        cues.cue("quarry_mark", 1, AgilityPairCuesB::quarryMark);
        cues.cue("reach_arc", 8, AgilityPairCuesB::reachArc);
        cues.cue("return_fire", 4, AgilityPairCuesB::returnFire);
        cues.cue("rising_hew", 7, AgilityPairCuesB::risingHew);
        cues.cue("run_it_down", 1, AgilityPairCuesB::runItDown);
        cues.cue("rune_etch", 16, AgilityPairCuesB::runeEtch);
        cues.cue("runners_ration", 1, AgilityPairCuesB::runnersRation);
        cues.cue("running_dose", 1, AgilityPairCuesB::runningDose);
        cues.cue("running_pack", 1, AgilityPairCuesB::runningPack);
        cues.cue("saddle_drop", 8, AgilityPairCuesB::saddleDrop);
        cues.cue("sand_swim", 1, AgilityPairCuesB::sandSwim);
        cues.cue("scaffold_top", 14, AgilityPairCuesB::scaffoldTop);
        cues.cue("shadow_dash", 10, AgilityPairCuesB::shadowDash);
        cues.cue("shed_plating", 5, AgilityPairCuesB::shedPlating);
        cues.cue("shield_deflect", 6, AgilityPairCuesB::shieldDeflect);
        cues.cue("shield_roll", 1, AgilityPairCuesB::shieldRoll);
        cues.cue("sideways_smash", 1, AgilityPairCuesB::sidewaysSmash);
        cues.cue("skipping_stone", 9, AgilityPairCuesB::skippingStone);
        cues.cue("slick_slide", 14, AgilityPairCuesB::slickSlide);
        cues.cue("slide_tackle", 1, AgilityPairCuesB::slideTackle);
        cues.cue("sliding_draw", 7, AgilityPairCuesB::slidingDraw);
        cues.cue("sliding_tackle", 9, AgilityPairCuesB::slidingTackle);
        cues.cue("slipstream_pocket", 7, AgilityPairCuesB::slipstreamPocket);
        cues.cue("splitting_dash", 2, AgilityPairCuesB::splittingDash);
        cues.cue("springback_riposte", 7, AgilityPairCuesB::springbackRiposte);
        cues.cue("springback_rise", 8, AgilityPairCuesB::springbackRise);
        cues.cue("stasis_clock", 6, AgilityPairCuesB::stasisClock);
        cues.cue("stone_stride", 1, AgilityPairCuesB::stoneStride);
        cues.cue("studied_roll", 16, AgilityPairCuesB::studiedRoll);
        cues.cue("tailored_stride", 1, AgilityPairCuesB::tailoredStride);
        cues.cue("tuck_and_vanish", 1, AgilityPairCuesB::tuckAndVanish);
        cues.cue("wall_kick_off", 8, AgilityPairCuesB::wallKickOff);
        cues.cue("wall_spring_cut", 7, AgilityPairCuesB::wallSpringCut);
        cues.cue("wall_stasis", 11, AgilityPairCuesB::wallStasis);
        cues.cue("warded_reflexes", 12, AgilityPairCuesB::wardedReflexes);
        cues.cue("waterfall_latch", 8, AgilityPairCuesB::waterfallLatch);
        cues.cue("well_fed_stride", 1, AgilityPairCuesB::wellFedStride);
    }

    static void pickGroove(CueKit k) {
        double dx = k.number("dx", 0);
        double dz = k.number("dz", 0);
        // The dominant component points at the adjacent block. Stop on the near face.
        Vec3 normal = Math.abs(dx) > Math.abs(dz) ? new Vec3(-Math.signum(dx), 0, 0)
                : new Vec3(0, 0, -Math.signum(dz));
        Vec3 contact = k.at(dx, 1, dz).add(normal.multiply(0.516));
        Vec3 across = CueKit.side(normal);
        double t = Math.min(1, (k.age() + 1) / 4.0);
        Vec3[] scar = {Vec3.ZERO, across.multiply(0.024).add(0, -0.12 * t, 0),
                across.multiply(-0.018).add(0, -0.17 * t, 0), new Vec3(0, -0.42 * t, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, contact, scar, new double[]{0.001, 0.023, 0.028, 0.002})
                .tint(0xFFDCAB).alpha(k.envelope(1, 9)));
        if (k.at(0)) {
            k.point(k.block(k.id("block", Id.minecraft("stone"))), contact, normal.multiply(0.07).add(0, -0.08, 0));
            k.sound("minecraft:block.grindstone.use", 0.22, k.number("pitch", 1));
        }
    }

    // Three fingers fold over the actual face the climber can reach.
    private static void pocketHandhold(CueKit k) {
        Vec3 face = k.vector("face", new Vec3(0, 0, 1));
        Vec3 along = CueKit.side(face);
        for (int i = -1; i <= 1; i++) {
            double grip = Shells.ease((k.age() + 2 - i) / 5.0);
            Vec3 knuckle = k.at(0, 0.53, 0).add(face.multiply(0.53)).add(along.multiply(i * 0.16));
            Vec3[] finger = {face.multiply(-0.28), face.multiply(-0.08).add(0, 0.05, 0),
                    face.multiply(0.02).add(0, 0.04, 0), face.multiply(0.19 * (1 - grip)).add(0, -0.14 * grip, 0),
                    face.multiply(0.32 * (1 - grip)).add(0, -grip * (0.32 - i * i * 0.09), 0)};
            k.mesh(i + 1, WorldMeshes.ribbon(MeshArt.BAND, knuckle, finger,
                    new double[]{0.002, 0.05, 0.064, 0.04, 0.001}).tint(0xFFE0A8).alpha(k.envelope(2, 5)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.5D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.2D);
        }
    }

    private static void quarryLand(CueKit k) {
        MotionArt.gust(k, 0, k.anchor(), 0.25D, 1.3D, 0, 8, 0xD0C8BC);
        if (k.at(0)) {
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
        MotionArt.sweep(k, 0, k.at(0.0D, -0.4D, 0.0D), facing, radius, 130.0D, 0, 8, MotionArt.WHITE);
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
        MotionArt.sweep(k, 0, k.at(0.0D, 1.0D, 0.0D), side, heading.add(0.0D, -0.3D, 0.0D), 1.1D, 150.0D, 0.45D, 0, 7,
                MotionArt.WHITE);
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
        Looks.gather(k, 0, k.at(0.0D, 0.03D, 0.0D), 0.8D, 1.2D, 0xB07CFF);
        if (k.at(0)) {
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
        MotionArt.gust(k, 0, k.anchor(), 0.5D, 1.8D, 0, 8, 0xE0D4BC);
        if (k.at(0)) {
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

    // Bamboo shoots climb the new uprights and unfurl a leaf at the last rung.
    private static void scaffoldTop(CueKit k) {
        int added = Math.clamp(k.integer("blocks", 1), 1, 8);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? 1 : -1;
            double t = Shells.ease((k.age() + 1 - 2 * i) / 8.0);
            double leaf = Shells.ease((k.age() - 5 - i) / 4.0);
            Vec3 tip = k.at(0.46 * side, 0.48 + added * t, 0.46 * side);
            Vec3[] shoot = {new Vec3(0, -0.74, 0), new Vec3(0.055 * side, -0.25, -0.04),
                    new Vec3(0, 0, 0), new Vec3(0.15 * side * leaf, 0.13, 0.035),
                    new Vec3(0.35 * side * leaf, 0.18 - 0.09 * leaf, -0.04)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, tip, shoot,
                    new double[]{0.002, 0.04, 0.027, 0.025 + 0.11 * leaf, 0.001})
                    .tint(0xD2ED85).alpha(k.envelope(2, 5)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.scaffolding.place", 0.7D, 1.0D);
            k.sound("minecraft:block.bamboo.place", 0.4D, 1.4D);
        }
    }

    private static void shadowDash(CueKit k) {
        if (k.at(0)) {
            StealthCues.smoke(k, k.at(0, 0.13D, 0), 2);
            k.sound("minecraft:entity.phantom.flap", 0.18D, 0.7D);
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
        MotionArt.impact(k, 0, k.anchor(), 0.9D, 0, 6, 0xDCE4EE);
        if (k.at(0)) {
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

    static void skippingStone(CueKit k) {
        // Two flaring sheets of spray peel off behind the foot.
        double t = (k.age() + 1.0) / k.lifetime();
        Vec3 back = k.heading().multiply(-t);
        for (int sign : new int[]{-1, 1}) {
            Vec3 side = CueKit.side(k.heading()).multiply(sign * t);
            double rise = t * (1 - t) * (sign > 0 ? 1.7 : 1.2);
            Vec3[] wake = {Vec3.ZERO, back.multiply(0.28).add(side.multiply(0.36)).add(0, rise, 0),
                    back.multiply(0.83).add(side.multiply(0.59)).add(0, rise * 0.83, 0), back.multiply(1.2).add(side)};
            k.mesh(sign + 1, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 0.08, 0), wake,
                    new double[]{0.001, 0.08, 0.035, 0.001}).tint(0xB4EDF9).alpha(k.envelope(1, 5)));
        }
        if (k.at(0)) {
            k.point(k.brush("minecraft:splash"), k.at(0.0D, 0.2D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.6D);
        }
    }

    private static void slickSlide(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        Vec3 heel = k.at(0.0D, 0.05D, 0.0D).subtract(k.motion().multiply(k.age()));
        Vec3 back = heading.multiply(-1.0D);
        MotionArt.thrust(k, 0, heel.add(side.multiply(0.2D)).add(back.multiply(1.0D)), heel.add(side.multiply(0.2D)), 0.08D, 0, 14,
                FROST.packed());
        MotionArt.thrust(k, 1, heel.subtract(side.multiply(0.2D)).add(back.multiply(1.0D)), heel.subtract(side.multiply(0.2D)), 0.08D,
                0, 14, FROST.packed());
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
        MotionArt.gust(k, 0, k.anchor(), heading, 0.15D, 0.7D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.shoot", 0.5D, 1.4D);
        }
    }

    private static void slidingTackle(CueKit k) {
        MotionArt.gust(k, 0, k.anchor(), 0.3D, 1.5D, 0, 9, 0xE0D4BC);
        MotionArt.impact(k, 1, k.at(0.0D, 0.6D, 0.0D), 1.0D, 0, 6, MotionArt.WHITE);
        if (k.at(0)) {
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
        MotionArt.thrust(k, 0, k.at(0.0D, 0.2D, 0.0D), k.at(0.0D, 1.6D, 0.0D).add(heading.multiply(0.4D)), 0.12D, 0, 7,
                0xFFF4D8);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
        }
    }

    private static void springbackRise(CueKit k) {
        MotionArt.gust(k, 0, k.anchor().subtract(k.motion().multiply(k.age())), 0.3D, 1.3D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.jump", 0.5D, 1.5D);
        }
    }

    static void stasisClock(CueKit k) {
        // A hanging strand sags onto the arrested shot and quivers to a stop.
        double bend = Math.sin(k.age() * 1.15) * 0.14 * Math.exp(-k.age() * 0.38);
        Vec3 side = CueKit.side(k.heading());
        Vec3[] thread = {side.multiply(-0.18).add(0, 0.46, 0), side.multiply(bend).add(0, 0.28, 0),
                side.multiply(-bend).add(0, 0.1, 0), Vec3.ZERO, side.multiply(0.09).add(0, -0.06, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), thread, new double[]{0.001, 0.019, 0.028, 0.044, 0.001})
                .tint(0xFFDD93).alpha(k.envelope(1, 5)));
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
        MotionArt.gust(k, 0, k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 0.2D, 0.9D, 6, 10, 0xC8F07A);
        if (k.at(9)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.2D);
        }
    }

    private static void tailoredStride(CueKit k) {
        k.sound("minecraft:item.armor.equip_iron", 0.25D, 1.2D);
    }

    private static void tuckAndVanish(CueKit k) {
        if (k.at(0)) {
            StealthCues.smoke(k, k.at(0.12D, 0.16D, 0D), 1);
            k.sound("minecraft:block.wool.break", 0.2D, 0.8D);
        }
    }

    private static void wallKickOff(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 wall = k.at(0.0D, 0.9D, 0.0D).subtract(heading.multiply(0.4D)).subtract(k.motion().multiply(k.age()));
        MotionArt.gust(k, 0, wall, heading, 0.2D, 0.9D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
    }

    private static void wallSpringCut(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 1.0D, 0.0D), k.heading(), 1.6D, 140.0D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.3D);
        }
    }

    static void wallStasis(CueKit k) {
        Vec3 side = CueKit.side(k.heading());
        double pull = Shells.ease((k.age() + 1) / 7.0);
        Vec3[] snag = {side.multiply(-0.6).add(0, 0.72, 0), side.multiply(-0.4).add(0, pull * 0.46, 0),
                new Vec3(0, -0.68 * (1 - pull), 0.18), side.multiply(0.52).add(0, 0.22 * pull, 0),
                side.multiply(0.78).add(0, 0.55, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 1, 0), snag, new double[]{0.001, 0.026, 0.045, 0.022, 0.001})
                .tint(0xF5D593).alpha(k.envelope(1, 4)));
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.4D, 1.6D);
            k.sound("minecraft:block.note_block.hat", 0.5D, 0.6D);
        }
    }

    private static void wardedReflexes(CueKit k) {
        // The glint splits at shoulder height, then the two flecks settle into the boots.
        double t = (k.age() + 1.0) / k.lifetime();
        for (int sign : new int[]{-1, 1}) {
            Vec3 side = CueKit.side(k.heading()).multiply(sign);
            double reach = (sign > 0 ? 0.6 : 0.45) * Math.sin(t * Math.PI);
            Vec3 glint = k.at(0, 1.38 - 1.24 * t, 0).add(side.multiply(0.24 + reach));
            k.mesh(sign + 1, WorldMeshes.sprite(MeshArt.BAND, glint, 0.052, 0.13)
                    .turn(sign * (t - 0.45) * 3.1).tint(0xCEFF94).alpha(k.envelope(1, 4)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
        }
    }

    private static void waterfallLatch(CueKit k) {
        Vec3 normal = k.vector("normal", k.heading().multiply(-1.0D));
        Vec3 contact = k.at(0.0D, 1.0D, 0.0D).subtract(normal.multiply(0.35D));
        MotionArt.gust(k, 0, contact.add(normal.multiply(0.05D)), normal, 0.15D, 0.8D, 0, 8, 0xA8DCF0);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.splash", 0.4D, 1.4D);
        }
    }

    private static void wellFedStride(CueKit k) {
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.burp"), k.anchor(), 0.2D, 1.4D);
        }
    }
}
