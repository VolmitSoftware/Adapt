package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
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
        cues.cue("bark_plates", 4, AgilityPairCuesA::barkPlates);
        cues.cue("bearing_dash", 1, AgilityPairCuesA::bearingDash);
        cues.cue("blast_rider", 1, AgilityPairCuesA::blastRider);
        cues.cue("blast_rider_land", 1, AgilityPairCuesA::blastRiderLand);
        cues.cue("blink_reflex", 1, AgilityPairCuesA::blinkReflex);
        cues.cue("bloodline_drain", 9, AgilityPairCuesA::bloodlineDrain);
        cues.cue("blur_lost", 1, AgilityPairCuesA::blurLost);
        cues.cue("bone_roll", 1, AgilityPairCuesA::boneRoll);
        cues.cue("boot_print", 3, AgilityPairCuesA::bootPrint);
        cues.cue("bottle_dodge", 1, AgilityPairCuesA::bottleDodge);
        cues.cue("breaching_dash", 1, AgilityPairCuesA::breachingDash);
        cues.cue("bridge_fade", 7, AgilityPairCuesA::bridgeFade);
        cues.cue("bridge_slab", 1, AgilityPairCuesA::bridgeSlab);
        cues.cue("cloud_wake", 1, AgilityPairCuesA::cloudWake);
        cues.cue("dive_roll", 1, AgilityPairCuesA::diveRoll);
        cues.cue("dune_plume", 1, AgilityPairCuesA::dunePlume);
        cues.cue("echo_dash", 10, AgilityPairCuesA::echoDash);
        cues.cue("ember_rescue", 1, AgilityPairCuesA::emberRescue);
        cues.cue("ember_wake", 1, AgilityPairCuesA::emberWake);
        cues.cue("fall_back", 1, AgilityPairCuesA::fallBack);
        cues.cue("fall_back_brace", 4, AgilityPairCuesA::fallBackBrace);
        cues.cue("familiar_volley", 6, AgilityPairCuesA::familiarVolley);
        cues.cue("flying_kick", 1, AgilityPairCuesA::flyingKick);
        cues.cue("gap_vault", 1, AgilityPairCuesA::gapVault);
        cues.cue("golem_catch", 1, AgilityPairCuesA::golemCatch);
        cues.cue("hamstring", 1, AgilityPairCuesA::hamstring);
        cues.cue("harvest_sprout", 1, AgilityPairCuesA::harvestSprout);
        cues.cue("harvest_sweep", 5, AgilityPairCuesA::harvestSweep);
        cues.cue("haystack_roll", 1, AgilityPairCuesA::haystackRoll);
        cues.cue("ink_kick", 40, AgilityPairCuesA::inkKick);
        cues.cue("iron_springboard", 2, AgilityPairCuesA::ironSpringboard);
        cues.cue("kicked_dirt", 6, AgilityPairCuesA::kickedDirt);
        cues.cue("kicked_dirt_burst", 1, AgilityPairCuesA::kickedDirtBurst);
        cues.cue("kite_shield", 1, AgilityPairCuesA::kiteShield);
        cues.cue("leap_frog", 1, AgilityPairCuesA::leapFrog);
        cues.cue("light_plating", 1, AgilityPairCuesA::lightPlating);
        cues.cue("low_slash", 4, AgilityPairCuesA::lowSlash);
        cues.cue("phase_dash", 4, AgilityPairCuesA::phaseDash);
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
        if (k.at(0)) {
            k.spiral(k.brush("bark"), chest.add(0.0D, -0.9D, 0.0D), Vec3.UP, 0.45D, 1.8D, 1.5D, 16, 0.0D, 0.0D, -0.02D);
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

    private static void blastRider(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("ember"), k.at(0.0D, 0.2D, 0.0D), 0.3D, 16, 0.25D, true);
            k.sound("minecraft:entity.generic.explode", 0.3D, 1.6D);
            k.sound("minecraft:item.firecharge.use", 0.5D, 1.2D);
        }
    }

    private static void blastRiderLand(CueKit k) {
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(new Rgb(40, 30, 26), 1.3F), k.at(0.0D, 0.03D, 0.0D), Vec3.UP, 8, 1.3D, 4);
            k.sound("minecraft:block.fire.extinguish", 0.4D, 1.4D);
        }
    }

    private static void blinkReflex(CueKit k) {
        Vec3 crossed = offset(k, 0.0D);
        Vec3 far = k.anchor().add(crossed);
        if (k.at(0)) {
            k.line(k.brush("tear_edge"), k.at(0.0D, 0.1D, 0.0D), k.at(0.0D, 1.9D, 0.0D), 10, Vec3.ZERO);
            k.line(k.brush("tear_edge"), far.add(0.0D, 0.1D, 0.0D), far.add(0.0D, 1.9D, 0.0D), 10, Vec3.ZERO);
            k.sound("adapt:agility.phase_through", 0.6D, 1.6D);
        }
    }

    private static void bloodlineDrain(CueKit k) {
        Vec3 toDasher = offset(k, 1.0D);
        Vec3 from = k.at(0.0D, 1.0D, 0.0D);
        if (k.age() <= 9) {
            double t = Math.min(1.0D, (k.age() + 1) / 8.0D);
            Vec3 head = from.add(toDasher.multiply(t));
            k.line(k.brush("blood_mote").tint(BLOOD), from.add(toDasher.multiply(Math.max(0.0D, t - 0.4D))), head, 5, Vec3.ZERO);
        }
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
            k.sound("adapt:agility.roll", 0.7D, 1.0D);
        }
    }

    private static void bootPrint(CueKit k) {
        Vec3 facing = k.heading().multiply(-1.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
        if (k.at(2)) {
            k.disc(k.brush("impact_ring"), k.anchor(), facing, 0.55D, 10, 0.0D, 0.0D);
        }
    }

    private static void bottleDodge(CueKit k) {
        Rgb potion = k.color("potion", new Rgb(120, 80, 160));
        Vec3 behind = k.anchor().subtract(k.heading().multiply(1.0D));
        if (k.at(0)) {
            k.sphere(k.dust(potion, 1.4F), behind.add(0.0D, 0.6D, 0.0D), 0.3D, 18, 0.2D, false);
            k.sound("minecraft:entity.splash_potion.break", 0.7D, 1.1D);
            k.sound("minecraft:entity.witch.throw", 0.5D, 1.4D);
        }
    }

    private static void breachingDash(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.8D, 0.9D);
        }
    }

    private static void bridgeFade(CueKit k) {
        if (k.at(6)) {
            k.sound("minecraft:block.amethyst_block.break", 0.4D, 1.6D);
        }
    }

    private static void bridgeSlab(CueKit k) {
        if (k.at(0)) {
            k.sound("adapt:architect.foundation_place", 0.4D, 1.5D);
        }
    }

    private static void cloudWake(CueKit k) {
        int kept = k.integer("kept", 1);
        if (k.at(0)) {
            k.ring(k.brush("minecraft:effect"), k.at(0.0D, 2.0D, 0.0D), 0.35D, 4 + 2 * Math.min(4, kept), 0.0D, 0.04D);
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.6D);
        }
    }

    private static void diveRoll(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("dustwave"), k.anchor(), 0.3D, 18, 0.3D);
            k.sound("adapt:kinetics.anvil_thud", 0.6D, 1.4D);
            k.sound("adapt:agility.roll", 0.6D, 0.9D);
        }
    }

    private static void dunePlume(CueKit k) {
    }

    private static void echoDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 start = k.anchor().add(path);
        double t = Math.min(1.0D, k.age() / 8.0D);
        Vec3 ghost = start.subtract(path.multiply(t));
        if (k.age() <= 8) {
            CueMotifs.silhouette(k, k.brush("afterimage"), ghost, 5, Vec3.ZERO);
        }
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
        if (k.at(0)) {
            CueMotifs.star(k, k.brush("rock_chip"), k.at(0.0D, 0.05D, 0.0D), Vec3.UP, 5, 0.7D, 3);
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
            k.sound("adapt:agility.wall_kick", 0.6D, 1.1D);
        }
    }

    private static void gapVault(CueKit k) {
        if (k.at(0)) {
            k.sound("adapt:agility.vault", 0.7D, 1.0D);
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
        if (k.at(0)) {
            k.arc(k.brush("minecraft:sweep_attack"), k.at(0.0D, 0.25D, 0.0D), k.heading(), 0.5D, 100.0D, 2, 0.0D, 0.0D);
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 0.6D);
        }
    }

    private static void harvestSprout(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.crop.plant", 0.3D, 1.4D);
        }
    }

    private static void harvestSweep(CueKit k) {
        Vec3 heading = k.heading();
        if (k.age() <= 4) {
            double swing = -70.0D + 35.0D * k.age();
            Vec3 blade = CueKit.turn(heading, swing);
            k.line(k.brush("speedline"), k.at(0.0D, 0.25D, 0.0D).add(blade.multiply(0.4D)), k.at(0.0D, 0.25D, 0.0D).add(blade.multiply(1.3D)),
                    4, Vec3.ZERO);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.crop.break", 0.6D, 1.2D);
        }
    }

    private static void haystackRoll(CueKit k) {
        CueKit.Brush landed = CueMotifs.ground(k, "block", "leaf_fall");
        if (k.at(0)) {
            CueMotifs.kickUp(k, landed, k.anchor(), 14, 0.3D);
            k.sound("minecraft:block.grass.break", 0.8D, 0.8D);
            k.sound("adapt:agility.roll", 0.6D, 1.0D);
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
        if (k.at(0)) {
            k.sphere(clod, k.anchor(), 0.15D, 16, 0.18D, false);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 1.1D);
        }
    }

    private static void kiteShield(CueKit k) {
        Vec3 back = flatUnit(offset(k, 0.0D), k.heading().multiply(-1.0D));
        Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(back.multiply(0.35D));
        if (k.at(0)) {
            k.disc(k.brush("steel_spark"), shield, back, 0.3D, 10, 0.12D, 0.08D);
            k.sound("minecraft:item.shield.block", 0.8D, 1.1D);
        }
    }

    private static void leapFrog(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("scuff"), k.anchor(), 0.5D, 16, 0.22D);
            k.sound("minecraft:entity.horse.jump", 0.8D, 1.1D);
            k.sound("minecraft:entity.horse.breathe", 0.6D, 1.4D);
        }
    }

    private static void lightPlating(CueKit k) {
    }

    private static void lowSlash(CueKit k) {
        Vec3 heading = k.heading();
        if (k.age() <= 3) {
            double swing = -60.0D + 40.0D * k.age();
            Vec3 blade = CueKit.turn(heading, swing);
            k.line(k.brush("speedline"), k.at(0.0D, 0.2D, 0.0D).add(blade.multiply(0.3D)), k.at(0.0D, 0.2D, 0.0D).add(blade.multiply(1.0D)), 4,
                    Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.6D);
        }
    }

    private static void phaseDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 far = k.anchor().add(path);
        Vec3 axis = path.lengthSquared() < 1.0E-6D ? k.heading() : path.normalize();
        if (k.at(0)) {
            k.disc(k.brush("tear_edge"), k.at(0.0D, 1.0D, 0.0D), axis, 0.7D, 16, -0.04D, 0.0D);
            k.sound("adapt:agility.phase_through", 0.8D, 1.2D);
        }
        if (k.at(3)) {
            k.disc(k.brush("tear_edge"), far.add(0.0D, 1.0D, 0.0D), axis, 0.7D, 16, 0.06D, 0.0D);
        }
    }

    private static void pickBite(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("rock_chip"), k.anchor(), k.heading().multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 40.0D, 8, 0.08D, 0.2D);
            k.sound("minecraft:block.grindstone.use", 0.5D, 1.4D);
        }
    }
}
