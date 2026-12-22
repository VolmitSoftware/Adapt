package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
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
    private static final int CLEAVE_TICKS = 10;
    private static final int SWEEP_TICKS = 3;
    private static final int CLEAVE_SEGMENTS = 6;
    private static final double BITE = Math.toRadians(8.0D);
    private static final int NICK_GONE = 8;
    private static final int CLAP_SLAM = 7;
    private static final int CLAP_PUSH = 10;

    private GolemancyHitCues() {
    }

    /** A plinth's surface: the vortex is sent every tick, so it is keyed to where it stands. */
    private record Spot(Vec3 at, int slot) {
    }

    static void register(CueSet cues) {
        cues.cue("bound", 12, GolemancyHitCues::bound);
        cues.cue("bind_fizzle", 1, GolemancyHitCues::bindFizzle);
        cues.cue("reborn", 1, GolemancyHitCues::reborn);
        cues.cue("core_crumble", 4, GolemancyHitCues::coreCrumble);
        cues.cue("shatter", 1, GolemancyHitCues::shatter);
        cues.cue("pack_channel", 400, GolemancyHitCues::packChannel);
        cues.cue("angler", 6, GolemancyHitCues::angler);
        cues.cue("break_work", 1, GolemancyHitCues::breakWork);
        cues.cue("rancher_hearts", 1, GolemancyHitCues::rancherHearts);
        cues.cue("full", 1, GolemancyHitCues::full);
        cues.cue("built", 1, GolemancyHitCues::built);
        cues.cue("repair", 1, GolemancyHitCues::repair);
        cues.cue("plinth", 12, GolemancyHitCues::plinth);
        cues.cue("infusion_swirl", 1, GolemancyHitCues::infusionSwirl);
        cues.cue("infusion_burst", 14, GolemancyHitCues::infusionBurst);
        cues.cue("infusion_fizzle", 10, GolemancyHitCues::infusionFizzle);
        cues.cue("brawler_hurl", 1, GolemancyHitCues::brawlerHurl);
        cues.cue("brew_rune", 1, GolemancyHitCues::brewRune);
        cues.cue("riposte_strike", 1, GolemancyHitCues::riposteStrike);
        cues.cue("springboard", 1, GolemancyHitCues::springboard);
        cues.cue("opening_bell", 6, GolemancyHitCues::openingBell);
        cues.cue("shield_toss", 1, GolemancyHitCues::shieldToss);
        cues.cue("sentry_ambush", 1, GolemancyHitCues::sentryAmbush);
        cues.cue("kennel_freeze", 1, GolemancyHitCues::kennelFreeze);
        cues.cue("kennel_wake", 1, GolemancyHitCues::kennelWake);
        cues.cue("temper", 1, GolemancyHitCues::temper);
        cues.cue("golem_cleave", CLEAVE_TICKS, GolemancyHitCues::golemCleave);
        cues.cue("golem_sunder", 14, GolemancyHitCues::golemSunder);
        cues.cue("golem_clap", 18, GolemancyHitCues::golemClap);
        cues.cue("masterwork_set", 16, GolemancyHitCues::masterworkSet);
        cues.cue("core_set", 10, GolemancyHitCues::coreSet);
    }

    /**
     * The golem's punch sweeps its cleave cone: a steel band at arm height runs across the arc in the direction of the
     * swing, a turquoise line rides its inner side and its leading edge bites in amber. Each swept mob shows a steel
     * nick where the edge met it and kicks dust as it is shoved. An owner standing in the cone sees no band in the
     * middle of the view, and none after tick 4. A Heavy Blow runs the band over twice the arc with a thicker amber edge.
     */
    static void golemCleave(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        double half = Math.toRadians(Math.max(10.0D, Math.min(170.0D, k.number("half", 60.0D))));
        Vec3 heading = GolemArt.heading(k.number("yaw", 0.0D));
        double centre = GolemArt.sweepAngle(heading);
        double start = centre + half;
        double share = Ease.OUT_QUAD.apply(Math.min(1.0D, (age + 1.0D) / SWEEP_TICKS));
        double edge = start - 2.0D * half * share;
        double fade = age <= SWEEP_TICKS ? 1.0D : Math.max(0.0D, 1.0D - (age - SWEEP_TICKS) / 6.0D);
        Vec3 arm = k.at(0.0D, height * 0.45D, 0.0D);
        boolean inCone = cameraInCone(k, heading, radius, half);
        if (!inCone || age <= SWEEP_TICKS) {
            for (int segment = 0; segment < CLEAVE_SEGMENTS; segment++) {
                double from = start - (start - edge) * segment / CLEAVE_SEGMENTS;
                double to = start - (start - edge) * (segment + 1.0D) / CLEAVE_SEGMENTS;
                Vec3 middle = arm.add(GolemArt.atAngle((from + to) * 0.5D).multiply(radius * 0.85D));
                if (inCone && k.inCentreThird(middle)) {
                    continue;
                }
                double near = k.nearCamera(middle);
                k.mesh(segment, WorldMeshes.arcBand(MeshArt.BAND, arm, radius * 0.85D, -0.10D, 0.10D, Math.min(from, to), Math.max(from, to))
                        .segments(6).tint(SkillMaterial.AXES_STEEL.packed()).alpha(0.75D * fade * near));
                k.mesh(CLEAVE_SEGMENTS + segment, WorldMeshes.arcBand(MeshArt.BAND, arm, radius * 0.80D, -0.03D, 0.03D, Math.min(from, to),
                        Math.max(from, to)).segments(6).tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(0.7D * fade * near));
            }
            double bite = Math.min(start, edge + BITE);
            Vec3 leading = arm.add(GolemArt.atAngle(edge).multiply(radius * 0.85D));
            if (!(inCone && k.inCentreThird(leading))) {
                double thick = k.flag("heavy") ? 0.2D : 0.1D;
                k.mesh(2 * CLEAVE_SEGMENTS, WorldMeshes.arcBand(MeshArt.BAND, arm, radius * 0.855D, -thick, thick, edge, bite).segments(3)
                        .tint(SkillMaterial.AXES_AMBER.packed()).alpha((k.flag("heavy") ? 1.0D : 0.8D) * fade * k.nearCamera(leading)));
            }
        }
        int nicks = 0;
        for (int index = 0; index < 3; index++) {
            Vec3 offset = k.args().vector("t" + index, null);
            if (offset == null) {
                continue;
            }
            nicks++;
            Vec3 contact = k.anchor().add(offset);
            Vec3 bearing = CueKit.flat(offset);
            double angle = bearing.lengthSquared() < 1.0E-6D ? centre : GolemArt.sweepAngle(bearing);
            int struck = Math.max(0, Math.min(SWEEP_TICKS - 1, (int) Math.round((start - angle) / (2.0D * half) * SWEEP_TICKS) - 1));
            if (age < struck) {
                continue;
            }
            double grow = Math.min(1.0D, (age - struck + 1.0D));
            double left = Math.max(0.0D, 1.0D - (age - struck) / (double) (NICK_GONE - struck));
            Vec3 tangent = GolemArt.atAngle(angle - Math.PI * 0.5D);
            Vec3 tilt = tangent.add(0.0D, -Math.tan(Math.toRadians(15.0D)), 0.0D);
            k.mesh(2 * CLEAVE_SEGMENTS + 1 + index, WorldMeshes.card(MeshArt.BAND, contact, new double[]{0.02D, 0.02D},
                    new double[]{0.175D * grow, -0.175D * grow}).axis(tilt).across(Vec3.UP).tint(SkillMaterial.AXES_STEEL.packed())
                    .alpha(0.9D * left * k.nearCamera(contact)));
            if (k.at(struck)) {
                Vec3 feet = k.groundAt(contact);
                Vec3 shove = bearing.lengthSquared() < 1.0E-6D ? heading : bearing.normalize();
                Id ground = k.id("g" + index, null);
                CueKit.Brush dust = ground == null ? k.brush("minecraft:poof") : k.block(ground);
                for (int puff = 0; puff < 2; puff++) {
                    k.point(dust, feet == null ? contact : feet, shove.multiply(0.08D).add(k.gauss(0.02D), 0.03D, k.gauss(0.02D)));
                }
            }
        }
        if (k.at(0) && nicks > 0) {
            k.sound("minecraft:item.axe.scrape", 0.4D, 1.2D + k.random().nextDouble() * 0.1D);
        }
    }

    /** Whether this client's camera stands inside the cone a cleave sweeps, a little wider than the cone itself. */
    private static boolean cameraInCone(CueKit k, Vec3 heading, double radius, double half) {
        CueKit.Camera camera = k.camera();
        if (camera == null) {
            return false;
        }
        Vec3 toward = CueKit.flat(camera.position().subtract(k.anchor()));
        double distance = toward.length();
        if (distance > radius + 0.5D) {
            return false;
        }
        return distance < 1.0E-3D || heading.dot(toward.normalize()) >= Math.cos(half + Math.toRadians(15.0D));
    }

    /**
     * Sunder bites the primary target: flakes of its armour, or of its hide when unarmoured, break from the side facing
     * the golem, fall, bounce once and lie at its feet, more of them the more stacks it carries.
     */
    static void golemSunder(CueKit k) {
        Id armor = k.id("armor", null);
        Vec3 from = k.vector("from", k.anchor().add(k.heading()));
        Vec3 at = AxesArt.struckPoint(k.anchor(), Math.max(0.5D, k.number("height", 1.8D)), from);
        AxesArt.armorFlakes(k, 0, at, armor, from, Math.max(1, k.integer("stacks", 1)));
        if (k.at(0)) {
            if (metal(armor)) {
                k.sound("minecraft:block.chain.break", 0.4D, 0.9D);
            } else {
                k.sound("minecraft:item.axe.strip", 0.4D, 1.2D);
            }
        }
    }

    /**
     * The guardian's clap, played at the owner's feet: on its slam a turquoise ring breaks on the ground at its feet,
     * a pressure front runs flat along the ground to the owner, and as it arrives a linen ring rolls out round the owner
     * and dust kicks at each pushed mob's feet.
     */
    static void golemClap(CueKit k) {
        int age = k.age();
        Vec3 offset = k.vector("from", Vec3.ZERO);
        Vec3 golemFeet = k.anchor().add(offset);
        Vec3 golemGround = ground(k, golemFeet);
        Id ground = k.id("ground", null);
        CueKit.Brush dust = ground == null ? k.brush("minecraft:poof") : k.block(ground);
        int rune = SkillMaterial.GOLEMANCY_RUNE.packed();
        if (age >= CLAP_SLAM && age <= CLAP_SLAM + 4) {
            double out = Shells.ease((age - CLAP_SLAM + 1.0D) / 3.0D);
            double left = 1.0D - Shells.ease((age - CLAP_SLAM) / 4.0D);
            k.mesh(0, GolemArt.edgeDisc(golemGround, Vec3.UP, 0.3D + 0.5D * out, 0.2D, rune, 0.7D * left));
        }
        if (k.at(CLAP_SLAM)) {
            k.cone(dust, golemGround, Vec3.UP, 60.0D, 3, 0.05D, 0.12D);
            k.sound(Id.minecraft("entity.iron_golem.attack"), golemFeet, 0.9D, 0.8D);
        }
        Vec3 path = CueKit.flat(offset.multiply(-1.0D));
        if (age >= CLAP_SLAM && age < CLAP_PUSH && path.lengthSquared() > 1.0E-6D) {
            double share = (age - CLAP_SLAM + 1.0D) / (CLAP_PUSH - CLAP_SLAM);
            Vec3 along = path.normalize();
            Vec3 at = golemFeet.add(path.multiply(share));
            Vec3 floor = ground(k, at);
            k.mesh(1, WorldMeshes.card(MeshArt.BAND, floor, new double[]{0.35D, 0.35D}, new double[]{0.125D, -0.125D}).axis(along)
                    .across(CueKit.side(along)).tint(rune).alpha(0.6D * k.nearCamera(floor)));
            k.point(dust, floor.add(along.multiply(0.15D)), along.multiply(0.04D).add(0.0D, 0.04D, 0.0D));
        }
        if (age >= CLAP_PUSH) {
            double radius = Math.max(0.6D, k.number("radius", 4.0D));
            double out = Shells.ease((age - CLAP_PUSH + 1.0D) / 6.0D);
            Vec3 floor = k.ground();
            k.mesh(2, GolemArt.edgeDisc(floor, Vec3.UP, 0.5D + (radius - 0.5D) * out, 0.35D, SkillMaterial.UNARMED_LINEN.packed(),
                    0.8D * (1.0D - out) * k.nearCamera(floor)));
        }
        if (k.at(CLAP_PUSH)) {
            for (int index = 0; index < 6; index++) {
                Vec3 mob = k.args().vector("m" + index, null);
                if (mob == null) {
                    continue;
                }
                Vec3 away = CueKit.flat(mob);
                Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.UP : away.normalize();
                Vec3 feet = ground(k, k.anchor().add(mob));
                for (int puff = 0; puff < 3; puff++) {
                    k.point(dust, feet, push.multiply(0.07D).add(k.gauss(0.02D), 0.05D, k.gauss(0.02D)));
                }
            }
            k.sound("minecraft:entity.player.attack.knockback", 0.7D, 0.9D + k.random().nextDouble() * 0.2D);
        }
    }

    /** The ground under {@code at}, or {@code at} itself over open air. */
    private static Vec3 ground(CueKit k, Vec3 at) {
        Vec3 floor = k.groundAt(at);
        return floor == null ? at : floor;
    }

    /**
     * The Masterwork Heart takes, after the menu closes: a copper rune ring closes on the golem's chest, a turquoise
     * heart flares at its centre as it shuts, and the ring fades into the filigree plate the golem then wears.
     */
    static void masterworkSet(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 chest = k.at(0.0D, height * 0.55D, 0.0D);
        double close = Shells.ease((age + 1.0D) / 8.0D);
        double radius = 0.9D - (0.9D - (0.2D + 0.15D * height)) * close;
        double fade = age < 10 ? Shells.ease((age + 1.0D) / 2.0D) : 1.0D - Shells.ease((age - 9.0D) / 6.0D);
        k.mesh(0, GolemArt.runeRing(chest, Vec3.UP, radius, 0.18D, age * 0.05D, SkillMaterial.GOLEMANCY_COPPER.packed(), 0.9D * fade));
        if (age >= 8) {
            double flare = Shells.ease((age - 7.0D) / 2.0D);
            double settle = 1.0D - Shells.ease((age - 10.0D) / 2.0D);
            Vec3 front = chest.add(CueKit.flat(k.heading()).multiply(0.2D + 0.15D * height));
            k.mesh(1, GolemArt.mark(GolemArt.STAR, front, 0.2D * flare, 0.0D, SkillMaterial.GOLEMANCY_RUNE.packed(), flare * settle));
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 1.1D);
            k.sound("minecraft:block.copper.place", 0.7D, 0.9D);
        }
    }

    /** The second core sets: a turquoise star flares where the second gem sits on the chest, with a small clink. */
    static void coreSet(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 facing = CueKit.flat(k.heading());
        Vec3 gem = k.at(0.0D, height * 0.55D + 0.11D, 0.0D).add(facing.multiply(0.2D + 0.15D * height + 0.02D))
                .add(CueKit.side(facing).multiply(0.08D));
        double flare = Shells.ease((age + 1.0D) / 2.0D);
        double left = 1.0D - Shells.ease((age - 2.0D) / 6.0D);
        k.mesh(0, GolemArt.mark(GolemArt.STAR, gem, 0.2D * flare, 0.0D, SkillMaterial.GOLEMANCY_RUNE.packed(), flare * left));
        if (k.at(0)) {
            k.sound("minecraft:block.copper.place", 0.6D, 1.3D);
            k.sound("minecraft:block.chain.place", 0.4D, 1.6D);
        }
    }

    private static boolean metal(Id armor) {
        if (armor == null) {
            return false;
        }
        String path = armor.path();
        return path.startsWith("iron_") || path.startsWith("chainmail_") || path.startsWith("golden_") || path.startsWith("diamond_")
                || path.startsWith("netherite_") || path.startsWith("copper_");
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

    /** The bond takes: the chest opens with the golem’s first breath. */
    private static void bound(CueKit k) {
        Vec3 chest = k.at(0, k.number("height", 2.7D) * 0.55D, 0);
        int tint = body(k).packed();
        double flare = Shells.ease((k.age() + 1.0D) / 3.0D);
        double gone = Shells.ease(k.age() / (k.lifetime() - 1.0D));
        k.mesh(0, GolemArt.mark(GolemArt.STAR, chest, 0.16D + 0.29D * flare, k.age() * 0.08D, tint, 1.0D - gone));
        double burst = Shells.ease((k.age() + 1.0D) / 9.0D);
        AnimusThreads.breathe(k, chest, tint, burst, 1 - gone);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.8D, 1.2D);
            k.sound("minecraft:block.beacon.power_select", 0.5D, 1.6D);
        }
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
        CueMotifs.scatter(k, k.brush("adapt:gear_spark", "minecraft:crit"), k.at(0, k.number("height", 2.7D) * 0.6D, 0), 0.2D, 10, 0.2D, false);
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
        CueMotifs.scatter(k, k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0, 1.0D, 0), 0.3D, 12, 0.22D, false);
        k.sound("minecraft:block.glass.break", 0.9D, 0.6D);
        k.sound("minecraft:entity.iron_golem.death", 0.4D, 1.2D);
    }

    /** A binding cord cinches the statue shut. An interrupted channel lets the ends slip loose. */
    private static void packChannel(CueKit k) {
        if (k.flag("abort")) {
            if (k.at(0)) {
                double from = k.number("radius", 0.55D);
                Vec3 at = k.at(0, 0.04D, 0);
                k.flourish(8, (int age) -> {
                    double t = Math.min(1.0D, age / 8.0D);
                    double radius = from + 0.6D * (1.0D - (1.0D - t) * (1.0D - t));
                    return AnimusThreads.gather(at, radius, 1 - t, 1 - t);
                });
            }
            return;
        }
        int age = k.age();
        int grow = Math.max(1, k.integer("grow", 4));
        int gathered = Math.max(grow + 1, k.integer("gathered", 30));
        int slam = k.integer("slam", 36);
        int fading = Math.min(slam - 1, k.integer("fading", slam - 3));
        if (age >= slam) {
            return;
        }
        double radius;
        if (age < grow) {
            double t = (double) age / grow;
            radius = 0.9D * (1.0D - (1.0D - t) * (1.0D - t) * (1.0D - t));
        } else if (age < gathered) {
            double t = (double) (age - grow) / (gathered - grow);
            radius = 0.9D - 0.35D * (1.0D - Math.cos(Math.PI * t)) / 2.0D;
        } else {
            radius = 0.55D - 0.05D * Shells.ease((double) (age - fading) / (slam - fading));
        }
        double alpha = Math.min(Shells.ease((age + 1.0D) / 3.0D), 1.0D - Shells.ease((double) (age - fading) / (slam - fading)));
        k.mesh(0, AnimusThreads.gather(k.at(0, .04, 0), radius, 1 - radius, alpha));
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
        CueMotifs.scatter(k, k.brush("adapt:xp_glint", "minecraft:happy_villager"), k.at(0, 1.6D, 0), 0.1D, 8, 0.08D, false);
        k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.8D);
    }

    /** A repaired golem pays out: a few glints pop over it. */
    private static void repair(CueKit k) {
        CueMotifs.scatter(k, k.brush("adapt:xp_glint", "minecraft:happy_villager"), k.anchor(), 0.3D, 5, 0.06D, false);
        k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.5D);
    }

    /** Plinth beats: an item settles onto the top under a closing rune ring, lifts away, or light climbs the four pedestals. */
    private static void plinth(CueKit k) {
        int effect = k.integer("effect", 0);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 5.0D);
        if (effect == 0) {
            double outer = 0.6D - 0.25D * Shells.ease((k.age() + 1.0D) / 6.0D);
            k.mesh(0, GolemArt.runeDisc(k.at(0, PLINTH_HEIGHT + 0.02D, 0), Vec3.UP, outer - 0.18D, outer, k.age() * 0.1D,
                    GolemArt.ANIMUS, fade));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.place", 0.6D, 1.5D);
            }
            return;
        }
        if (effect == 1) {
            if (k.at(0)) {
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.2D);
            }
            return;
        }
        double climb = Shells.ease((k.age() + 1.0D) / 8.0D);
        for (int i = 0; i < 4; i++) {
            Vec3 pedestal = CueKit.turn(new Vec3(2.0D, 0, 0), 90.0D * i);
            k.mesh(i, WorldMeshes.band(GolemArt.LIGHT, k.at(pedestal.x(), -0.45D, pedestal.z()), 0.36D, 0.0D, 0.2D + 1.3D * climb)
                    .segments(16).repeat(2.0D).tint(GolemArt.ANIMUS).alpha(0.85D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.activate", 0.6D, 1.4D);
        }
    }

    /**
     * One frame of the infusion vortex: a rune ring in the recipe's tint turns and tightens over the plinth carrying a
     * glyph at the head of each of its four arms; threads of light run from the glyphs into the core, and a star grows
     * there as they pull together. Sent every tick, so its surfaces are keyed to the plinth.
     */
    private static void infusionSwirl(CueKit k) {
        int tint = k.color("tint", ANIMUS).packed();
        double radius = k.number("radius", 2.0D);
        double angle = k.number("angle", 0.0D);
        double height = k.number("height", 1.0D);
        double progress = k.number("progress", 0.0D);
        int phase = k.integer("phase", 0);
        Vec3 core = k.at(0, CORE_HEIGHT, 0);
        Vec3 spot = new Vec3(Math.floor(k.anchor().x()), Math.floor(k.anchor().y()), Math.floor(k.anchor().z()));
        GolemArt.Slots slots = (int slot, WorldMeshes.Mesh mesh) -> k.keyed(new Spot(spot, slot), mesh);
        double fade = Shells.ease(progress * 12.0D);
        slots.mesh(0, GolemArt.runeRing(k.at(0, height, 0), Vec3.UP, Math.max(0.05D, radius), 0.26D, -angle, tint, fade));
        for (int arm = 0; arm < 4; arm++) {
            double turn = Math.PI * 0.5D * arm;
            Vec3 head = k.at(Math.cos(angle + turn) * radius, height, Math.sin(angle + turn) * radius);
            slots.mesh(1 + arm, GolemArt.mark(GolemArt.GLYPH, head, 0.42D, 0.0D, tint, fade));
            if (phase >= 1) {
                GolemArt.rope(slots, 5 + arm * 3, 3, head, core, 0.0D, 1.0D, 0.018D, progress * 60.0D, tint, 0.55D * fade);
            }
        }
        double gather = phase >= 2 ? (progress - 0.85D) / 0.15D : 0.0D;
        double swell = Math.min(1.0D, Math.max(0.0D, (progress - 0.25D) / 0.6D));
        slots.mesh(17, GolemArt.mark(GolemArt.STAR, core, 0.15D + 0.35D * swell + 0.6D * gather, progress * 40.0D, tint,
                Math.min(1.0D, 0.3D + swell)));
        Id hum = k.id("hum", null);
        if (hum != null) {
            k.sound(hum, core, k.number("volume", 0.6D), k.number("pitch", 1.0D));
        }
    }

    /** The infusion lands: the core's star flares and fades as a line of light runs out across the floor. */
    private static void infusionBurst(CueKit k) {
        int tint = k.color("tint", ANIMUS).packed();
        double gone = Shells.ease(k.age() / (k.lifetime() - 1.0D));
        double flare = Shells.ease((k.age() + 1.0D) / 3.0D);
        k.mesh(0, GolemArt.mark(GolemArt.STAR, k.at(0, CORE_HEIGHT, 0), 0.7D + 1.1D * flare, k.age() * 0.06D, tint, 1.0D - gone));
        double out = Shells.ease((k.age() + 1.0D) / 10.0D);
        k.mesh(1, GolemArt.edgeDisc(k.at(0, PLINTH_HEIGHT, 0), Vec3.UP, 0.4D + 3.0D * out, 0.4D, tint, 1.0D - out));
        k.mesh(2, GolemArt.runeDisc(k.at(0, PLINTH_HEIGHT + 0.01D, 0), Vec3.UP, 0.2D + 1.4D * out, 0.5D + 1.5D * out,
                k.age() * 0.05D, tint, 0.8D * (1.0D - gone)));
        if (k.at(0)) {
            k.scatter(k.brush("adapt:xp_glint", "minecraft:end_rod").tint(Rgb.of(tint)), k.at(0, CORE_HEIGHT, 0), 6, 0.2D, 0.05D);
            k.sound("minecraft:block.beacon.power_select", 0.6D, 1.4D);
            k.sound("minecraft:block.amethyst_block.resonate", 0.9D, 1.1D);
        }
    }

    /** The infusion fails: the glyphs fling outward and sink as the ring widens and goes out. */
    private static void infusionFizzle(CueKit k) {
        int tint = k.color("tint", ANIMUS).packed();
        double radius = k.number("radius", 1.0D);
        double angle = k.number("angle", 0.0D);
        double height = k.number("height", 1.2D);
        double t = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double fade = 1.0D - t;
        double reach = radius + 1.6D * t;
        double sunk = height - 0.6D * t;
        k.mesh(0, GolemArt.runeRing(k.at(0, sunk, 0), Vec3.UP, reach, 0.26D * fade + 0.02D, -angle - 0.6D * t, tint, fade));
        for (int arm = 0; arm < 4; arm++) {
            double turn = angle + Math.PI * 0.5D * arm + 0.6D * t;
            k.mesh(1 + arm, GolemArt.mark(GolemArt.GLYPH, k.at(Math.cos(turn) * reach, sunk, Math.sin(turn) * reach), 0.42D * fade + 0.05D,
                    t * 3.0D, tint, fade));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:smoke"), k.at(0, CORE_HEIGHT, 0), 3, 0.2D, 0.01D);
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

    /** The opening bell: a bronze line of light rings out in the plane of the punch with knuckle sparks at its heart. */
    private static void openingBell(CueKit k) {
        Vec3 facing = k.heading();
        double out = Shells.ease((k.age() + 1.0D) / k.lifetime());
        k.mesh(0, GolemArt.edgeDisc(k.anchor(), facing, 0.25D + 0.5D * out, 0.18D, BRONZE.packed(), 1.0D - out));
        if (k.at(0)) {
            k.cone(k.brush("adapt:knuckle_spark", "minecraft:crit"), k.anchor(), facing, 30.0D, 5, 0.15D, 0.3D);
            k.sound("minecraft:block.bell.use", 0.6D, 1.6D);
        }
    }

    /** The bearer swings its shield: a steel arc across the front and a clank. */
    private static void shieldToss(CueKit k) {
        k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.heading(), 0.9D, 120.0D, 8, 0.0D, 0.0D);
        k.sound("minecraft:item.shield.block", 0.6D, 1.1D);
    }

    /** A sentry's ambush: a crack star breaks out where it struck. */
    private static void sentryAmbush(CueKit k) {
        k.point(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), new Vec3(0.06D, 0.05D, 0.018D));
        k.sound("minecraft:entity.player.attack.crit", 0.26D, 0.8D);
    }

    /** The pet is held, as sound only: the stasis shell field carries the hold. */
    private static void kennelFreeze(CueKit k) {
        k.sound("minecraft:block.beacon.deactivate", 0.5D, 1.6D);
    }

    /** The hold breaks: the shell glints crack outward. */
    private static void kennelWake(CueKit k) {
        double height = k.number("height", 1.0D);
        CueMotifs.scatter(k, k.brush("adapt:ore_glint", "minecraft:end_rod"), k.at(0, height * 0.5D - 0.6D, 0), Math.max(0.5D, height * 0.6D), 10, 0.15D, false);
        k.sound("minecraft:block.beacon.activate", 0.5D, 1.6D);
    }

    /** Stone plates set, as sound only, deeper with each stack: the plate layer carries the count. */
    private static void temper(CueKit k) {
        int stacks = Math.max(1, Math.min(5, k.integer("stacks", 1)));
        k.sound("minecraft:block.stone.place", 0.6D, 1.2D - 0.08D * stacks);
    }
}
