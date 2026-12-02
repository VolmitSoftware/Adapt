package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Golemancy's secondary beats: binding, rebirth, rituals, plinth work, golem hits and work feedback. */
final class GolemancyHitCues {
    private static final Rgb ANIMUS = Rgb.of(0x7FE8D8);
    private static final Rgb FROST = Rgb.of(0xBFE8FF);
    private static final Rgb COPPER = Rgb.of(0xD9824A);
    private static final Rgb IRON = Rgb.of(0xC8CCD2);
    private static final Rgb BONE = Rgb.of(0xE8E0C8);
    private static final Rgb BRONZE = Rgb.of(0xD8A040);
    private static final double CORE_HEIGHT = 1.15D;
    private static final double PLINTH_HEIGHT = 0.55D;

    private GolemancyHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bound", 1, GolemancyHitCues::bound);
        cues.cue("bind_fizzle", 1, GolemancyHitCues::bindFizzle);
        cues.cue("reborn", 1, GolemancyHitCues::reborn);
        cues.cue("core_crumble", 4, GolemancyHitCues::coreCrumble);
        cues.cue("shatter", 1, GolemancyHitCues::shatter);
        cues.cue("pack_channel", 400, GolemancyHitCues::packChannel);
        cues.cue("rise", 40, GolemancyHitCues::rise);
        cues.cue("angler", 6, GolemancyHitCues::angler);
        cues.cue("break_work", 1, GolemancyHitCues::breakWork);
        cues.cue("rancher_hearts", 1, GolemancyHitCues::rancherHearts);
        cues.cue("full", 1, GolemancyHitCues::full);
        cues.cue("built", 1, GolemancyHitCues::built);
        cues.cue("repair", 1, GolemancyHitCues::repair);
        cues.cue("plinth", 1, GolemancyHitCues::plinth);
        cues.cue("infusion_swirl", 1, GolemancyHitCues::infusionSwirl);
        cues.cue("infusion_burst", 3, GolemancyHitCues::infusionBurst);
        cues.cue("infusion_fizzle", 10, GolemancyHitCues::infusionFizzle);
        cues.cue("brawler_hurl", 1, GolemancyHitCues::brawlerHurl);
        cues.cue("brew_rune", 1, GolemancyHitCues::brewRune);
        cues.cue("riposte_strike", 1, GolemancyHitCues::riposteStrike);
        cues.cue("springboard", 1, GolemancyHitCues::springboard);
        cues.cue("opening_bell", 1, GolemancyHitCues::openingBell);
        cues.cue("shield_toss", 1, GolemancyHitCues::shieldToss);
        cues.cue("sidestep", 1, GolemancyHitCues::sidestep);
        cues.cue("sentry_ambush", 1, GolemancyHitCues::sentryAmbush);
        cues.cue("kennel_freeze", 1, GolemancyHitCues::kennelFreeze);
        cues.cue("kennel_wake", 1, GolemancyHitCues::kennelWake);
        cues.cue("temper", 1, GolemancyHitCues::temper);
        cues.cue("axe_throw", 7, GolemancyHitCues::axeThrow);
    }

    private static Rgb body(CueKit k) {
        return switch (k.args().text("body", "")) {
            case "FROST" -> FROST;
            case "COPPER" -> COPPER;
            case "BONE" -> BONE;
            case "IRON" -> IRON;
            default -> ANIMUS;
        };
    }

    private static CueKit.Brush animus(CueKit k) {
        return k.brush("adapt:animus", "minecraft:end_rod");
    }

    /** The bond takes: the core flares in the golem's chest in the body's colour. */
    private static void bound(CueKit k) {
        Vec3 chest = k.at(0, k.number("height", 2.7D) * 0.6D, 0);
        k.sphere(k.brush("adapt:ore_glint", "minecraft:wax_off").tint(body(k)), chest, 0.15D, 10, 0.12D, false);
        k.sound("minecraft:block.amethyst_block.resonate", 0.8D, 1.2D);
        k.sound("minecraft:block.beacon.power_select", 0.5D, 1.6D);
    }

    /** The bond slips: threads unravel out of the chest. */
    private static void bindFizzle(CueKit k) {
        Vec3 chest = k.at(0, k.number("height", 2.7D) * 0.6D, 0);
        for (int i = 0; i < 6; i++) {
            Vec3 spoke = CueKit.turn(new Vec3(1, 0, 0), 60.0D * i);
            k.point(animus(k), chest.add(spoke.multiply(0.3D)), spoke.multiply(0.08D).add(0, 0.04D, 0));
        }
        k.sound("minecraft:block.fire.extinguish", 0.4D, 1.6D);
        k.sound("minecraft:block.amethyst_block.break", 0.3D, 0.6D);
    }

    /** Reborn: gear sparks fly off the rebuilt chest. */
    private static void reborn(CueKit k) {
        k.sphere(k.brush("adapt:gear_spark", "minecraft:crit"), k.at(0, k.number("height", 2.7D) * 0.6D, 0), 0.2D, 10, 0.2D, false);
        k.sound("minecraft:block.amethyst_block.resonate", 0.8D, 1.2D);
        k.sound("minecraft:block.beacon.power_select", 0.6D, 1.4D);
    }

    /** A void core crumbles in the hand, as sound only: the cue sits in front of the camera. */
    private static void coreCrumble(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.5D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.deepslate.break", 0.4D, 1.5D);
        }
    }

    /** A spent frame shatters into a low spray of shards. */
    private static void shatter(CueKit k) {
        k.sphere(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0, 1.0D, 0), 0.3D, 12, 0.22D, false);
        k.sound("minecraft:block.glass.break", 0.9D, 0.6D);
        k.sound("minecraft:entity.iron_golem.death", 0.4D, 1.2D);
    }

    /** Packing: animus is drawn down out of the frame in a tightening spiral to a point at its feet. */
    private static void packChannel(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", 40));
        double height = k.number("height", 2.7D);
        double t = Math.min(1.0D, (double) k.age() / ticks);
        if (k.every(4)) {
            double radius = 0.15D + 1.0D * (1.0D - t);
            k.spiral(animus(k), k.at(0, height * (1.0D - t) * 0.9D, 0), Vec3.UP.multiply(-1.0D), radius, 0.01D, 0.0D, 3, -k.age() * 30.0D, 0.0D, 0.0D);
        }
        if (k.every(10)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.8D + 0.8D * t);
        }
    }

    /** Waking from the statue, as sound only: the golem's own growth is the read. */
    private static void rise(CueKit k) {
        if (k.at(Math.max(1, k.integer("ticks", 20)))) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.5D);
        }
    }

    /** Casting flicks a line out in an arc; a catch throws a short spout of water. */
    private static void angler(CueKit k) {
        if (!k.flag("catch")) {
            Vec3 golem = k.entity("golem");
            if (golem != null && k.during(0, 5)) {
                Vec3 hand = golem.add(0, 1.6D, 0);
                Vec3 span = k.anchor().subtract(hand);
                double t = (k.age() + 1) / 6.0D;
                k.point(k.brush("adapt:thread", "minecraft:end_rod"), hand.add(span.multiply(t)).add(0, 1.2D * t * (1.0D - t), 0), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.fishing_bobber.throw", 0.6D, 1.0D);
            }
            return;
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:tide_glint", "minecraft:splash"), k.anchor(), Vec3.UP, 20.0D, 6, 0.2D, 0.3D);
            k.sound("minecraft:entity.fishing_bobber.splash", 0.6D, 1.0D);
        }
    }

    /** The golem's blow throws the block's chips away from it. */
    private static void breakWork(CueKit k) {
        Vec3 golem = k.entity("golem");
        Vec3 away = golem == null ? Vec3.UP : CueKit.flat(k.anchor().subtract(golem));
        if (away.lengthSquared() < 1.0E-6D) {
            away = Vec3.UP;
        }
        Id block = k.id("block", null);
        CueKit.Brush chips = block != null ? k.block(block) : k.brush("adapt:rock_chip");
        k.cone(chips, k.anchor(), away.normalize().add(0, 0.6D, 0), 40.0D, 6, 0.12D, 0.25D);
        Id sound = k.id("sound", null);
        if (sound != null) {
            k.sound(sound, k.anchor(), 0.8D, 0.9D);
        }
    }

    /** A few hearts over the bred pair. */
    private static void rancherHearts(CueKit k) {
        k.scatter(k.brush("minecraft:heart"), k.at(0, 0.8D, 0), 3, 0.3D, 0.0D);
        k.sound("minecraft:entity.generic.eat", 0.8D, 1.0D);
    }

    /** The golem is full: a puff of grey over its head and a low refusal. */
    private static void full(CueKit k) {
        k.scatter(k.brush("adapt:shade", "minecraft:smoke"), k.at(0, 0.2D, 0), 3, 0.15D, 0.02D);
        k.sound("minecraft:entity.villager.no", 0.3D, 1.4D);
    }

    /** A new body stirs: a small glint pops over it with a chime. */
    private static void built(CueKit k) {
        k.sphere(k.brush("adapt:xp_glint", "minecraft:happy_villager"), k.at(0, 1.6D, 0), 0.1D, 8, 0.08D, false);
        k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.8D);
    }

    /** A repaired golem pays out, as sound only. */
    private static void repair(CueKit k) {
        k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.5D);
    }

    /** Plinth beats: an item settles onto the top, lifts away, or the circle wakes out to its pedestals. */
    private static void plinth(CueKit k) {
        int effect = k.integer("effect", 0);
        if (effect == 0) {
            k.ring(animus(k), k.at(0, PLINTH_HEIGHT + 0.3D, 0), 0.3D, 8, 0.04D, 0.0D);
            k.sound("minecraft:block.amethyst_block.place", 0.6D, 1.5D);
            return;
        }
        if (effect == 1) {
            k.sound("minecraft:entity.item.pickup", 0.5D, 1.2D);
            return;
        }
        for (int i = 0; i < 4; i++) {
            Vec3 pedestal = CueKit.turn(new Vec3(2.0D, 0, 0), 90.0D * i);
            k.line(k.brush("adapt:rune_glyph", "minecraft:end_rod"), k.at(pedestal.x(), 0.1D, pedestal.z()),
                    k.at(pedestal.x(), 1.2D, pedestal.z()), 5, new Vec3(0, 0.02D, 0));
        }
        k.sound("minecraft:block.beacon.activate", 0.6D, 1.4D);
    }

    /** One frame of the infusion vortex: four rune heads on their arms, pulling to the core. */
    private static void infusionSwirl(CueKit k) {
        Rgb tint = k.color("tint", ANIMUS);
        double radius = k.number("radius", 2.0D);
        double angle = k.number("angle", 0.0D);
        double height = k.number("height", 1.0D);
        int phase = k.integer("phase", 0);
        int stamp = (int) Math.round(k.number("progress", 0.0D) * 1000.0D);
        Vec3 core = k.at(0, CORE_HEIGHT, 0);
        for (int arm = 0; arm < 4; arm++) {
            double turn = Math.PI * 0.5D * arm;
            Vec3 head = k.at(Math.cos(angle + turn) * radius, height, Math.sin(angle + turn) * radius);
            k.point(k.brush("adapt:rune_glyph", "minecraft:enchant").tint(tint), head, Vec3.ZERO);
            if (phase >= 1 && (stamp + arm) % 5 == 0) {
                k.line(animus(k).tint(tint), head, core, 4, Vec3.ZERO);
            }
        }
        Id hum = k.id("hum", null);
        if (hum != null) {
            k.sound(hum, core, k.number("volume", 0.6D), k.number("pitch", 1.0D));
        }
    }

    /** The infusion lands: the core flares and one tinted ring runs out across the floor. */
    private static void infusionBurst(CueKit k) {
        Rgb tint = k.color("tint", ANIMUS);
        if (k.at(0)) {
            k.sphere(k.brush("adapt:xp_glint", "minecraft:end_rod").tint(tint), k.at(0, CORE_HEIGHT, 0), 0.1D, 12, 0.2D, false);
            k.sound("minecraft:block.beacon.power_select", 0.6D, 1.4D);
            k.sound("minecraft:block.amethyst_block.resonate", 0.9D, 1.1D);
        }
        if (k.at(2)) {
            k.ring(k.dust(tint, 1.0F), k.at(0, PLINTH_HEIGHT, 0), 1.4D, 20, 0.0D, 0.0D);
        }
    }

    /** The infusion fails: the arms fling outward and sink. */
    private static void infusionFizzle(CueKit k) {
        Rgb tint = k.color("tint", ANIMUS);
        double radius = k.number("radius", 1.0D);
        double angle = k.number("angle", 0.0D);
        double height = k.number("height", 1.2D);
        double t = k.age() / 9.0D;
        double reach = radius + 1.6D * t;
        double sunk = height - 0.6D * t;
        for (int arm = 0; arm < 4; arm++) {
            double turn = angle + Math.PI * 0.5D * arm + 0.6D * t;
            k.point(k.brush("adapt:rune_glyph", "minecraft:enchant").tint(tint), k.at(Math.cos(turn) * reach, sunk, Math.sin(turn) * reach),
                    new Vec3(0, -0.02D, 0));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.deactivate", 0.5D, 0.7D);
            k.sound("minecraft:block.fire.extinguish", 0.35D, 0.6D);
        }
    }

    /** The golem hurls its grip: an impact ring snaps and knuckle sparks burst along the throw. */
    private static void brawlerHurl(CueKit k) {
        Vec3 hurl = k.vector("direction", Vec3.UP);
        Vec3 dir = hurl.lengthSquared() < 1.0E-6D ? Vec3.UP : hurl.normalize();
        k.disc(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), dir, 0.4D, 1, 0.0D, 0.0D);
        k.cone(k.brush("adapt:knuckle_spark", "minecraft:crit"), k.anchor(), dir, 25.0D, 5, 0.2D, 0.4D);
        k.sound("minecraft:entity.iron_golem.attack", 0.7D, 0.9D);
    }

    /** A brewed rune takes, as sound only: the tinted rune layer carries the effect. */
    private static void brewRune(CueKit k) {
        k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.3D);
    }

    /** The riposte lands: two steel arcs cross on the target. */
    private static void riposteStrike(CueKit k) {
        Vec3 facing = k.heading();
        k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor().add(0, 0.25D, 0), CueKit.turn(facing, 45.0D), 0.5D, 90.0D, 6, 0.0D, -0.05D);
        k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor().add(0, -0.25D, 0), CueKit.turn(facing, -45.0D), 0.5D, 90.0D, 6, 0.0D, 0.05D);
        k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.1D);
    }

    /** The springboard throws a spring cone up from under the feet. */
    private static void springboard(CueKit k) {
        k.cone(k.brush("adapt:spring", "minecraft:item_slime"), k.anchor(), Vec3.UP, 20.0D, 6, 0.25D, 0.4D);
        k.sound("minecraft:block.piston.extend", 0.5D, 1.4D);
        k.sound("minecraft:entity.slime.jump", 0.6D, 1.0D);
    }

    /** The opening bell: a bronze ring in the plane of the punch with knuckle sparks at its heart. */
    private static void openingBell(CueKit k) {
        Vec3 facing = k.heading();
        k.cone(k.brush("adapt:knuckle_spark", "minecraft:crit"), k.anchor(), facing, 30.0D, 5, 0.15D, 0.3D);
        k.disc(k.dust(BRONZE, 1.0F), k.anchor(), facing, 0.5D, 12, 0.0D, 0.0D);
        k.sound("minecraft:block.bell.use", 0.6D, 1.6D);
    }

    /** The bearer swings its shield: a steel arc across the front and a clank. */
    private static void shieldToss(CueKit k) {
        k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.heading(), 0.9D, 120.0D, 8, 0.0D, 0.0D);
        k.sound("minecraft:item.shield.block", 0.6D, 1.1D);
    }

    /** The frame sidesteps the shot, as sound only. */
    private static void sidestep(CueKit k) {
        k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.4D);
    }

    /** A sentry's ambush: a crack star breaks out where it struck. */
    private static void sentryAmbush(CueKit k) {
        CueMotifs.star(k, k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), Vec3.UP, 6, 0.5D, 3);
        k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.8D);
    }

    /** The pet is held, as sound only: the stasis shell field carries the hold. */
    private static void kennelFreeze(CueKit k) {
        k.sound("minecraft:block.beacon.deactivate", 0.5D, 1.6D);
    }

    /** The hold breaks: the shell glints crack outward. */
    private static void kennelWake(CueKit k) {
        double height = k.number("height", 1.0D);
        k.sphere(k.brush("adapt:ore_glint", "minecraft:end_rod"), k.at(0, height * 0.5D - 0.6D, 0), Math.max(0.5D, height * 0.6D), 10, 0.15D, false);
        k.sound("minecraft:block.beacon.activate", 0.5D, 1.6D);
    }

    /** Stone plates set, as sound only, deeper with each stack: the plate layer carries the count. */
    private static void temper(CueKit k) {
        int stacks = Math.max(1, Math.min(5, k.integer("stacks", 1)));
        k.sound("minecraft:block.stone.place", 0.6D, 1.2D - 0.08D * stacks);
    }

    /** A thrown axe turns over and over along its arc and bites at the end. */
    private static void axeThrow(CueKit k) {
        Vec3 span = k.vector("span", Vec3.ZERO);
        if (k.during(0, 5)) {
            double t = (k.age() + 1) / 6.0D;
            Vec3 at = k.anchor().add(span.multiply(t)).add(0, 0.8D * t * (1.0D - t), 0);
            Vec3 spin = CueKit.side(span.lengthSquared() < 1.0E-6D ? new Vec3(1, 0, 0) : span.normalize())
                    .multiply(Math.cos(k.age() * 1.6D) * 0.25D).add(0, Math.sin(k.age() * 1.6D) * 0.25D, 0);
            k.point(k.brush("adapt:steel_spark", "minecraft:crit"), at.add(spin), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.trident.throw", 0.4D, 1.3D);
        }
        if (k.at(6)) {
            k.sound("minecraft:item.axe.strip", 0.6D, 1.1D);
        }
    }
}
