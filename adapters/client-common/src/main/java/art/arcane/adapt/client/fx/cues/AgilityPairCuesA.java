package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues, Arrow Pitons through Pick Brake's bite. */
final class AgilityPairCuesA {
    private static final Rgb BLOOD = new Rgb(150, 18, 24);

    private AgilityPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("arrow_piton", 3, AgilityPairCuesA::arrowPiton);
        cues.cue("bark_plates", 12, AgilityPairCuesA::barkPlates);
        cues.cue("bearing_dash", 1, AgilityPairCuesA::bearingDash);
        cues.cue("blast_rider", 8, AgilityPairCuesA::blastRider);
        cues.cue("blast_rider_land", 12, AgilityPairCuesA::blastRiderLand);
        cues.cue("blink_reflex", 8, AgilityPairCuesA::blinkReflex);
        cues.cue("bloodline_drain", 9, AgilityPairCuesA::bloodlineDrain);
        cues.cue("blur_lost", 1, AgilityPairCuesA::blurLost);
        cues.cue("bone_roll", 1, AgilityPairCuesA::boneRoll);
        cues.cue("boot_print", 10, AgilityPairCuesA::bootPrint);
        cues.cue("bottle_dodge", 10, AgilityPairCuesA::bottleDodge);
        cues.cue("breaching_dash", 1, AgilityPairCuesA::breachingDash);
        cues.cue("bridge_fade", 7, AgilityPairCuesA::bridgeFade);
        cues.cue("bridge_slab", 7, AgilityPairCuesA::bridgeSlab);
        cues.cue("cloud_wake", 10, AgilityPairCuesA::cloudWake);
        cues.cue("dive_roll", 12, AgilityPairCuesA::diveRoll);
        cues.cue("dune_plume", 1, AgilityPairCuesA::dunePlume);
        cues.cue("echo_dash", 10, AgilityPairCuesA::echoDash);
        cues.cue("ember_rescue", 1, AgilityPairCuesA::emberRescue);
        cues.cue("ember_wake", 1, AgilityPairCuesA::emberWake);
        cues.cue("fall_back", 1, AgilityPairCuesA::fallBack);
        cues.cue("fall_back_brace", 16, AgilityPairCuesA::fallBackBrace);
        cues.cue("familiar_volley", 6, AgilityPairCuesA::familiarVolley);
        cues.cue("flying_kick", 1, AgilityPairCuesA::flyingKick);
        cues.cue("gap_vault", 1, AgilityPairCuesA::gapVault);
        cues.cue("golem_catch", 1, AgilityPairCuesA::golemCatch);
        cues.cue("hamstring", 7, AgilityPairCuesA::hamstring);
        cues.cue("harvest_sprout", 1, AgilityPairCuesA::harvestSprout);
        cues.cue("harvest_sweep", 8, AgilityPairCuesA::harvestSweep);
        cues.cue("haystack_roll", 1, AgilityPairCuesA::haystackRoll);
        cues.cue("ink_kick", 40, AgilityPairCuesA::inkKick);
        cues.cue("iron_springboard", 2, AgilityPairCuesA::ironSpringboard);
        cues.cue("kicked_dirt", 6, AgilityPairCuesA::kickedDirt);
        cues.cue("kicked_dirt_burst", 8, AgilityPairCuesA::kickedDirtBurst);
        cues.cue("kite_shield", 8, AgilityPairCuesA::kiteShield);
        cues.cue("leap_frog", 8, AgilityPairCuesA::leapFrog);
        cues.cue("light_plating", 1, AgilityPairCuesA::lightPlating);
        cues.cue("low_slash", 7, AgilityPairCuesA::lowSlash);
        cues.cue("phase_dash", 10, AgilityPairCuesA::phaseDash);
        cues.cue("pick_bite", 1, AgilityPairCuesA::pickBite);
    }

    private static Vec3 offset(CueKit k, double fallbackY) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", fallbackY), k.number("dz", 0.0D));
    }

    private static Vec3 flatUnit(Vec3 vector, Vec3 fallback) {
        Vec3 flat = CueKit.flat(vector);
        return flat.lengthSquared() < 1.0E-6D ? fallback : flat.normalize();
    }

    private static void arrowPiton(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.hit", 0.7D, 1.4D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.bamboo.step", 0.5D, 0.7D);
        }
    }

    private static void barkPlates(CueKit k) {
        Vec3 chest = k.anchor();
        Looks.gather(k, 0, chest.add(0.0D, -0.9D, 0.0D), 0.7D, 1.8D, 0x7A5634);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.cherry_wood.hit", 0.5D, 0.7D);
        }
    }

    private static void bearingDash(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.lodestone_compass.lock", 0.6D, 1.4D);
        }
    }

    /** Hot air peels backwards from the heels. One tongue curls under first. */
    static void blastRider(CueKit k) {
        Vec3 forward = flatUnit(k.vector("direction", k.heading()), k.heading());
        Vec3 side = CueKit.side(forward);
        for (int i = 0; i < 2; i++) {
            double t = (k.age() + 1 - i) / (8.0 - i);
            if (t <= 0 || t >= 1) continue;
            Vec3 heel = side.multiply(i == 0 ? .18 : -.21).add(0, .12, 0);
            Vec3 tail = forward.multiply(-(.3 + t * (i == 0 ? 1.66 : 1.04)));
            MeshArt.taper(k, i, i == 0 ? 0xFFBD70 : 0xEF6537, .088, 1 - t * t,
                    heel, heel.add(tail.multiply(.18)).add(0, -.12, 0),
                    heel.multiply(1.6).add(tail.multiply(.46)).add(0, -.26 * t, 0),
                    heel.multiply(1.9).add(tail.multiply(.76)).add(0, .13 - .42 * t, 0),
                    heel.add(tail).add(0, .24 - .21 * t, 0));
        }
        if (k.at(0)) k.sound("minecraft:item.firecharge.use", .5, 1.2);
    }

    /** The last coal skids, buckles up and goes cold. */
    static void blastRiderLand(CueKit k) {
        double t = (k.age() + 1) / 12.0;
        double slide = Shells.ease(t);
        double lift = .23 * Math.sin(Math.PI * t);
        Vec3 tip = new Vec3(.12 - .21 * t, .06, .22 + .75 * slide);
        MeshArt.taper(k, 0, t < .4 ? 0xFF9942 : 0x87645A, .079, 1 - t,
                new Vec3(-.13, .05, -.21 + .6 * t), new Vec3(-.06, .04, .08 + .53 * t),
                tip.add(.13, lift, -.1), tip.add(.1, lift * .63, .08), tip);
        if (k.at(0)) k.sound("minecraft:block.fire.extinguish", .4, 1.4);
    }

    private static void blinkReflex(CueKit k) {
        // The server sends each end once. Fold the local edge towards the other side.
        Vec3 fold = flatUnit(offset(k, 0), k.heading()).multiply(Shells.ease((k.age() + 1) / 6.0));
        Vec3[] slit = {new Vec3(0, 0.15, 0), fold.multiply(0.13).add(0, 0.53, 0),
                fold.multiply(0.52).add(0, 0.84, 0), fold.multiply(0.21).add(0, 1.05, 0),
                fold.multiply(-0.14).add(0, 1.7, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), slit, new double[]{0.001, 0.061, 0.12, 0.07, 0.001})
                .tint(0xC38ADD).alpha(k.envelope(1, 5)));
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.6D);
        }
    }

    private static void bloodlineDrain(CueKit k) {
        Vec3 toDasher = offset(k, 1.0D);
        Vec3 from = k.at(0.0D, 1.0D, 0.0D);
        double t = Math.min(1.0D, (k.age() + 1) / 6.0D);
        Looks.tether(k, 0, from, from.add(toDasher.multiply(t)), 0.05D, MotionArt.strength(k, 0, 9, 0.4D), BLOOD.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.hurt", 0.3D, 1.6D);
        }
        if (k.at(8)) {
            k.sound(Id.minecraft("entity.player.burp"), from.add(toDasher), 0.25D, 1.6D);
        }
    }

    private static void blurLost(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.3D, 1.5D);
        }
    }

    private static void boneRoll(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("bone_shard"), k.at(0.0D, 0.2D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.6D, 0.0D), 45.0D, 10, 0.15D, 0.3D);
            k.sound("minecraft:block.bone_block.break", 0.8D, 1.0D);
            k.sound("minecraft:item.armor.equip_leather", 0.7D, 1.0D);
        }
    }

    private static void bootPrint(CueKit k) {
        MotionArt.impact(k, 0, k.anchor(), 1.1D, 2, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
    }

    private static void bottleDodge(CueKit k) {
        Rgb potion = k.color("potion", new Rgb(120, 80, 160));
        Vec3 behind = k.anchor().subtract(k.heading());
        // Liquid thrown off the shoulder falls in three drops of different weights.
        for (int i = 0; i < 3; i++) {
            double t = Math.clamp((k.age() - i + 1.0) / (7 + i), 0, 1);
            Vec3 drift = CueKit.side(k.heading()).multiply(t * (i - 0.75) * 0.72);
            Vec3 drop = behind.add(drift).add(0, 0.83 + 1.8 * t - 2.55 * t * t, 0);
            k.mesh(i, WorldMeshes.sprite(MeshArt.BAND, drop, 0.06 - i * 0.011, 0.068 + t * t * 0.049)
                    .tint(potion.packed()).alpha(k.envelope(1, 3)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.7D, 1.1D);
            k.sound("minecraft:entity.witch.throw", 0.5D, 1.4D);
        }
    }

    private static void breachingDash(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.8D, 0.9D);
        }
    }

    // The loose ends of the seam come apart at different speeds, falling into the gap.
    private static void bridgeFade(CueKit k) {
        for (int i = 0; i < 3; i++) {
            double t = Math.max(0, (k.age() + 1.0 - i) / (7 - i));
            Vec3 corner = k.at(i == 1 ? -0.42 : 0.38, 0.49 - t * t * (0.75 + i * 0.23), i == 2 ? -0.4 : 0.3);
            Vec3[] curl = {new Vec3(-0.09, 0.25 * t, 0), new Vec3(0.06, 0.12, 0.09),
                    new Vec3(0.025, 0.02, 0), new Vec3(-0.08, -0.11, 0.075)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, corner, curl, new double[]{0.001, 0.045, 0.072, 0.002})
                    .tint(0xB9D8FF).alpha(0.76 * (1 - t)));
        }
        if (k.at(2)) {
            k.sound("minecraft:block.amethyst_block.break", 0.22, 1.6);
        }
    }

    // A single silver stitch pulls across the top of the new footing, then slips down its lip.
    private static void bridgeSlab(CueKit k) {
        double t = Shells.ease((k.age() + 1) / 4.0);
        double flip = Math.floorMod((int) Math.floor(k.anchor().x()) + (int) Math.floor(k.anchor().z()), 2) == 0 ? 1 : -1;
        Vec3[] seam = {new Vec3(-0.51, -0.16, -0.19 * flip), new Vec3(-0.49, 0, -0.24 * flip),
                new Vec3(-0.19, 0.025, -0.08 * flip), new Vec3(0.11, 0.006, 0.17 * flip),
                new Vec3(0.51, 0.01, 0.22 * flip), new Vec3(0.52, -0.22, 0.14 * flip)};
        for (int i = 1; i < seam.length; i++) {
            seam[i] = seam[0].add(seam[i].subtract(seam[0]).multiply(t));
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 0.523, 0), seam,
                new double[]{0.001, 0.042, 0.07, 0.045, 0.065, 0.001}).tint(0xC4FAFF).alpha(k.envelope(1, 4)));
        if (k.at(0)) {
            k.sound("minecraft:block.glass.place", 0.22, flip > 0 ? 1.32 : 1.57);
        }
    }

    private static void cloudWake(CueKit k) {
        // One wisp of brew catches in the wake for each cloud carried.
        int kept = Math.clamp(k.integer("kept", 1), 1, 4);
        for (int i = 0; i < kept; i++) {
            double t = Math.clamp((k.age() + 1.0 - i) / 7.0, 0, 1);
            Vec3 back = k.heading().multiply(-t * (0.64 + i * 0.14));
            Vec3 side = CueKit.side(k.heading()).multiply(i % 2 == 0 ? 0.34 : -0.28);
            Vec3[] vapor = {Vec3.ZERO, back.multiply(0.6).add(side.multiply(t)), back.add(0, t * 0.23, 0),
                    back.add(side.multiply(-t)).add(0, t * 0.48, 0)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 1.74 - i * 0.18, 0), vapor,
                    new double[]{0.001, 0.074, 0.045, 0.001}).tint(0xE8D8FF).alpha(t * k.envelope(1, 5)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.6D);
        }
    }

    static void diveRoll(CueKit k) {
        // The glancing strike gouges a furrow and peels up a single curl of turf.
        double t = Shells.ease((k.age() + 1) / 7.0);
        Vec3 travel = k.heading().multiply(t);
        Vec3 side = CueKit.side(k.heading()).multiply(0.25);
        Vec3[] plough = {travel.multiply(-0.55), Vec3.ZERO, travel.multiply(0.4).add(side.multiply(0.4)),
                travel.multiply(0.87).add(side).add(0, 0.14 * t, 0), travel.add(side).add(0, 0.34 * t, 0),
                travel.multiply(0.8).add(side).add(0, 0.41 * t, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 0.05, 0), plough,
                new double[]{0.001, 0.095, 0.13, 0.09, 0.045, 0.001}).tint(0xD4B185).alpha(k.envelope(1, 5)));
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.6D, 1.4D);
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 0.9D);
        }
    }

    private static void dunePlume(CueKit k) {
    }

    private static void echoDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 start = k.anchor().add(path);
        double t = Math.min(1.0D, k.age() / 8.0D);
        MotionArt.afterimage(k, 0, start.subtract(path.multiply(t)), Vec3.ZERO, 0, 10, 0xC4B0FF);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(9)) {
            k.sound("minecraft:entity.phantom.flap", 0.5D, 0.8D);
        }
    }

    private static void emberRescue(CueKit k) {
        Vec3 push = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        if (k.at(0)) {
            k.cone(k.brush("ember"), k.at(0.0D, 0.1D, 0.0D), push.multiply(-1.0D).add(0.0D, 0.8D, 0.0D), 35.0D, 12, 0.1D, 0.25D);
            k.sound("minecraft:entity.blaze.shoot", 0.4D, 1.4D);
        }
    }

    private static void emberWake(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("minecraft:lava"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.lava.pop", 0.4D, 1.3D);
        }
    }

    private static void fallBack(CueKit k) {
        Vec3 push = flatUnit(offset(k, 0.0D), k.heading());
        if (k.at(0)) {
            k.cone(CueMotifs.ground(k, "block", "dirt_clod"), k.at(0.0D, 0.05D, 0.0D), push.multiply(-1.0D).add(0.0D, 0.7D, 0.0D),
                    35.0D, 6, 0.1D, 0.2D);
            k.sound("minecraft:entity.iron_golem.repair", 0.6D, 1.3D);
        }
    }

    private static void fallBackBrace(CueKit k) {
        MotionArt.crack(k, 0, k.anchor(), 0.8D, 0, 16, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.anvil.place", 0.35D, 1.7D);
        }
    }

    private static void familiarVolley(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.5D, 1.8D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.note_block.hat", 0.4D, 1.5D);
        }
    }

    private static void flyingKick(CueKit k) {
        Vec3 kick = flatUnit(offset(k, 0.0D), k.heading());
        Vec3 hit = k.at(0.0D, k.number("height", 1.0D), 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("gust"), hit, kick, 35.0D, 12, 0.2D, 0.45D);
            k.sound("minecraft:entity.player.attack.knockback", 0.9D, 0.8D);
            k.sound("minecraft:entity.breeze.jump", 0.6D, 1.1D);
        }
    }

    static void gapVault(CueKit k) {
        Vec3 span = offset(k, 0);
        Vec3 wind = CueKit.side(span);
        if (k.at(0)) {
            k.flourish(10, age -> {
                double t = (age + 1.0) / 10;
                Vec3[] wake = new Vec3[6];
                for (int i = 0; i < wake.length; i++) {
                    double u = Math.max(0, t - (5 - i) * 0.08);
                    wake[i] = span.multiply(u).add(wind.multiply(0.18 * Math.sin(u * 7))).add(0, 3.3 * u * (1 - u), 0);
                }
                return WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 0.09, 0), wake,
                        new double[]{0.001, 0.021, 0.054, 0.074, 0.04, 0.001})
                        .tint(0xFFBE61).alpha(MeshArt.fade(age, 10));
            });
            k.sound("minecraft:entity.breeze.slide", 0.7D, 1.0D);
            k.sound("minecraft:entity.rabbit.jump", 0.8D, 0.8D);
        }
    }

    private static void golemCatch(CueKit k) {
        Vec3 golem = k.entity("golem");
        Vec3 at = golem == null ? k.anchor() : golem;
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), at.add(0.0D, 0.6D, 0.0D), Vec3.UP, 60.0D, 8, 0.1D, 0.2D);
            k.sound("minecraft:block.anvil.place", 0.5D, 1.6D);
            k.sound("minecraft:entity.iron_golem.step", 0.8D, 0.8D);
        }
    }

    private static void hamstring(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 0.25D, 0.0D), k.heading(), 0.8D, 110.0D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 0.6D);
        }
    }

    private static void harvestSprout(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.crop.plant", 0.3D, 1.4D);
        }
    }

    private static void harvestSweep(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 0.25D, 0.0D), k.heading(), 1.3D, 140.0D, 0, 8, 0xD8F0B0);
        if (k.at(2)) {
            k.sound("minecraft:block.crop.break", 0.6D, 1.2D);
        }
    }

    private static void haystackRoll(CueKit k) {
        CueKit.Brush landed = CueMotifs.ground(k, "block", "leaf_fall");
        if (k.at(0)) {
            CueMotifs.kickUp(k, landed, k.anchor(), 14, 0.3D);
            k.sound("minecraft:block.grass.break", 0.8D, 0.8D);
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.0D);
        }
    }

    private static void inkKick(CueKit k) {
        Rgb ink = new Rgb(24, 22, 34);
        if (k.at(0)) {
            k.cone(k.brush("ink"), k.at(0.0D, 0.3D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 70.0D, 20, 0.15D, 0.4D);
            k.sound("minecraft:entity.squid.squirt", 0.8D, 0.8D);
            k.sound("minecraft:entity.player.splash", 0.7D, 0.8D);
        }
        double strength = k.envelope(6, 12);
        if (k.age() >= 4 && k.every(3)) {
            for (int i = 0; i < k.count(6, strength); i++) {
                Vec3 spot = k.at(k.gauss(1.3D), 0.6D + k.gauss(0.8D), k.gauss(1.3D));
                k.point(k.dust(ink, 1.2F), spot, new Vec3(k.gauss(0.01D), 0.005D, k.gauss(0.01D)));
            }
        }
    }

    private static void ironSpringboard(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 35.0D, 8, 0.15D, 0.3D);
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.4D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.anvil.land", 0.3D, 1.8D);
        }
    }

    private static void kickedDirt(CueKit k) {
        Vec3 line = offset(k, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.8D, 1.2D);
        }
        if (k.during(1, 5)) {
            double t = k.age() / 6.0D;
            k.point(k.brush("dirt_clod"), k.at(0.0D, 0.2D, 0.0D).add(line.multiply(t)), Vec3.ZERO);
        }
    }

    private static void kickedDirtBurst(CueKit k) {
        CueKit.Brush clod = CueMotifs.ground(k, "block", "dirt_clod");
        MotionArt.impact(k, 0, k.anchor(), 0.9D, 0, 6, 0xB08A64);
        if (k.at(0)) {
            k.scatter(clod, k.anchor(), 6, 0.15D, 0.18D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 1.1D);
        }
    }

    private static void kiteShield(CueKit k) {
        Vec3 back = flatUnit(offset(k, 0.0D), k.heading().multiply(-1.0D));
        Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(back.multiply(0.35D));
        MotionArt.impact(k, 0, shield, 0.9D, 0, 7, 0xDCE4EE);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 1.1D);
        }
    }

    private static void leapFrog(CueKit k) {
        // Two scuffs where the hind hooves leave the ground, one beat apart.
        for (int hoof = 0; hoof < 2; hoof++) {
            double t = Shells.ease((k.age() + 1 - hoof) / 6.0);
            Vec3 side = CueKit.side(k.heading()).multiply(hoof == 0 ? 0.37 : -0.37);
            Vec3 heel = k.at(0, 0.08, 0).add(side).subtract(k.heading().multiply(0.54));
            Vec3 kick = k.heading().multiply((-0.7 - hoof * 0.15) * t);
            Vec3[] dirt = {Vec3.ZERO, kick.multiply(0.4), kick.multiply(0.77).add(0, t * 0.19, 0),
                    kick.add(side.multiply(0.3)).add(0, t * 0.28, 0)};
            k.mesh(hoof, WorldMeshes.ribbon(MeshArt.BAND, heel, dirt, new double[]{0.001, 0.1, 0.047, 0.001})
                    .tint(0xB89972).alpha(k.envelope(1, 4)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.horse.jump", 0.8D, 1.1D);
            k.sound("minecraft:entity.horse.breathe", 0.6D, 1.4D);
        }
    }

    private static void lightPlating(CueKit k) {
    }

    private static void lowSlash(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 0.2D, 0.0D), k.heading(), 1.0D, 120.0D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.6D);
        }
    }

    private static void phaseDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 far = k.anchor().add(path);
        Vec3 axis = path.lengthSquared() < 1.0E-6D ? k.heading() : path.normalize();
        int rift = 0xB070E0;
        MotionArt.gust(k, 0, k.at(0.0D, 1.0D, 0.0D), axis, 0.9D, 0.3D, 0, 7, rift);
        MotionArt.gust(k, 1, far.add(0.0D, 1.0D, 0.0D), axis, 0.3D, 1.0D, 3, 7, rift);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.8D, 1.2D);
        }
    }

    private static void pickBite(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("rock_chip"), k.anchor(), k.heading().multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 40.0D, 8, 0.08D, 0.2D);
            k.sound("minecraft:block.grindstone.use", 0.5D, 1.4D);
        }
    }
}
