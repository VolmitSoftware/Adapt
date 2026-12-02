package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Excavation's coded cues: clod hits, ground shocks, sonar shells and short sound beats for the quiet procs. */
public final class ExcavationCues {
    private static final Rgb SOIL = Rgb.of(0x7A5A3A);
    private static final Rgb ORE = Rgb.of(0xE8C44A);

    private ExcavationCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("potion_splash", 4, ExcavationCues::potionSplash);
        cues.cue("burning_clod", 2, (CueKit k) -> once(k, "minecraft:item.firecharge.use", 0.5D, 1.2D));
        cues.cue("rune_surface", 4, ExcavationCues::runeSurface);
        cues.cue("trench_shove", 2, ExcavationCues::trenchShove);
        cues.cue("ambush_launch", 2, ExcavationCues::ambushLaunch);
        cues.cue("ashen_cushion", 2, (CueKit k) -> cushion(k, "minecraft:block.soul_sand.fall"));
        cues.cue("magma_lick", 2, (CueKit k) -> cushion(k, "minecraft:block.fire.extinguish"));
        cues.cue("soft_cushion", 2, (CueKit k) -> cushion(k, "minecraft:block.rooted_dirt.step"));
        cues.cue("bone_payout", 2, ExcavationCues::bonePayout);
        cues.cue("curse_surface", 10, ExcavationCues::curseSurface);
        cues.cue("burrow", 2, ExcavationCues::burrow);
        cues.cue("clod_impact", 3, ExcavationCues::clodImpact);
        cues.cue("dirt_ballast", 2, ExcavationCues::dirtBallast);
        cues.cue("dirt_smear", 2, (CueKit k) -> once(k, "minecraft:block.mud.place", 0.5D, 1.4D));
        cues.cue("earth_pillar", 4, ExcavationCues::earthPillar);
        cues.cue("ender_ripple", 2, (CueKit k) -> once(k, "minecraft:block.ender_chest.close", 0.3D, 1.6D));
        cues.cue("foundation_pour", 2, (CueKit k) -> once(k, "minecraft:block.rooted_dirt.place", 0.7D, 0.7D));
        cues.cue("furrow", 2, (CueKit k) -> once(k, "minecraft:item.hoe.till", 0.5D, 0.9D));
        cues.cue("grave_rise", 17, ExcavationCues::graveRise);
        cues.cue("ground_heave", 4, ExcavationCues::groundHeave);
        cues.cue("ground_listener", 2, (CueKit k) -> once(k, "minecraft:entity.warden.heartbeat", 0.5D, 1.4D));
        cues.cue("hanging_launch", 2, (CueKit k) -> once(k, "minecraft:entity.evoker.prepare_attack", 0.3D, 1.6D));
        cues.cue("haste_tier", 5, ExcavationCues::hasteTier);
        cues.cue("landshaper_slam", 16, ExcavationCues::landshaperSlam);
        cues.cue("mud_coat", 2, (CueKit k) -> once(k, "minecraft:block.mud.hit", 0.6D, 1.0D));
        cues.cue("mud_fleck", 2, (CueKit k) -> once(k, "minecraft:block.mud.break", 0.5D, 1.1D));
        cues.cue("omni_mode", 2, ExcavationCues::omniMode);
        cues.cue("pit_snare", 4, ExcavationCues::pitSnare);
        cues.cue("rooted_launch", 4, ExcavationCues::rootedLaunch);
        cues.cue("seismic_ping", 40, ExcavationCues::seismicPing);
        cues.cue("shaft_spring", 3, ExcavationCues::shaftSpring);
        cues.cue("shield_foxhole", 2, ExcavationCues::shieldFoxhole);
        cues.cue("sinkhole", 4, ExcavationCues::sinkhole);
        cues.cue("sonar", 40, ExcavationCues::sonar);
        cues.cue("spoil_merge", 2, (CueKit k) -> once(k, "minecraft:block.rooted_dirt.place", 0.4D, 1.4D));
        cues.cue("treasure", 7, ExcavationCues::treasure);
        cues.cue("unbroken_chime", 2, (CueKit k) -> once(k, "minecraft:block.note_block.chime", 0.4D, k.number("pitch", 1.0D)));
        ExcavationHitCues.register(cues);
    }

    /** One sound on the first tick and nothing drawn. */
    static void once(CueKit k, String sound, double volume, double pitch) {
        if (k.at(0)) {
            k.sound(sound, volume, pitch);
        }
    }

    private static CueKit.Brush soil(CueKit k) {
        Id block = k.id("block", null);
        return block != null ? k.block(block) : k.brush("adapt:dirt_clod");
    }

    /** A flat ground shock: a decal ring at the radius for this tick, travelling outward. */
    private static void shock(CueKit k, CueKit.Brush brush, int start, int frames, double from, double to, double y) {
        if (k.during(start, start + frames - 1)) {
            double t = frames <= 1 ? 1.0D : (double) (k.age() - start) / (frames - 1);
            double radius = from + (to - from) * t;
            k.ring(brush, k.at(0, y, 0), radius, 6 + (int) (radius * 5), 0.0D, 0.0D);
        }
    }

    /** A backstab lands on an unaware mob: one dark burst and the crit. */
    private static void ambushLaunch(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:knuckle_spark").tint(Rgb.of(0x3A1F4A)), k.anchor(), 0.2D, 8, 0.15D, false);
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 0.6D);
        }
    }

    /** A cushioned landing: the ground's own sound, muffled further on a full negation. */
    private static void cushion(CueKit k, String sound) {
        if (k.at(0)) {
            k.sound(sound, 0.5D, 0.7D);
            Id thud = k.id("thud", null);
            if (thud != null) {
                k.sound(thud, k.anchor(), 0.6D, 0.6D);
            }
        }
    }

    /** Bone shards pop from the corpse with the payout. */
    private static void bonePayout(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:bone_shard"), k.at(0, 0.2D, 0), Vec3.UP, 40.0D, 5, 0.15D, 0.25D);
            k.sound("minecraft:block.bone_block.fall", 0.5D, 1.2D);
        }
    }

    /** The cleansed item breaks out of the block top through a soil collar and sheds a short curl of curse smoke. */
    private static void curseSurface(CueKit k) {
        if (k.at(0)) {
            k.ring(soil(k), k.at(0, -0.15D, 0), 0.35D, 8, 0.06D, 0.15D);
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.7D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
        }
        if (k.during(2, 8) && k.every(3)) {
            k.point(k.brush("adapt:shade"), k.at(k.gauss(0.1D), 0.1D + 0.05D * k.age(), k.gauss(0.1D)), new Vec3(0, 0.04D, 0));
        }
    }

    /** The shaft mouth opens with one crown of its own soil. */
    private static void burrow(CueKit k) {
        if (k.at(0)) {
            k.ring(soil(k), k.at(0, 0.1D, 0), 0.45D, 10, 0.08D, 0.22D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.8D);
        }
    }

    /** The clod bursts in its own block and an impact ring snaps out. */
    private static void clodImpact(CueKit k) {
        if (k.at(0)) {
            k.sphere(soil(k), k.anchor(), 0.15D, 10, 0.2D, false);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 1.0D);
            k.sound("minecraft:entity.player.attack.knockback", 0.4D, 0.8D);
        }
        if (k.during(0, 1)) {
            k.disc(k.brush("adapt:impact_ring"), k.anchor(), k.heading(), 0.3D + 0.3D * k.age(), 8, 0.0D, 0.0D);
        }
    }

    /** One dirt slap marks each end of the escape. */
    private static void dirtBallast(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:dirt_clod"), k.at(0, 0.1D, 0), 0.4D, 8, 0.06D, 0.08D);
            k.sound("minecraft:block.gravel.fall", 0.6D, 0.8D);
        }
    }

    /** Cracks open under the thrown mob and a burst of earth is flung the way it is pushed. */
    private static void earthPillar(CueKit k) {
        Vec3 push = k.vector("push", Vec3.ZERO);
        Vec3 away = push.lengthSquared() > 1.0E-6D ? CueKit.flat(push).normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
            k.sound("minecraft:entity.evoker_fangs.attack", 0.4D, 0.7D);
        }
        if (k.during(0, 1)) {
            double reach = 0.35D + 0.3D * k.age();
            for (int crack = 0; crack < 5; crack++) {
                Vec3 spoke = CueKit.turn(away, crack * 72.0D + 17.0D * (crack % 2));
                k.point(soil(k), k.at(spoke.x() * reach, 0.04D, spoke.z() * reach), spoke.multiply(0.02D));
            }
        }
        if (k.at(2)) {
            k.cone(soil(k), k.at(0, 0.6D, 0), away.add(0, 0.9D, 0), 35.0D, 6, 0.15D, 0.28D);
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.6D);
        }
    }

    /** The soil cracks open and earth heaves three times as the grave mob claws out. */
    private static void graveRise(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:dirt_clod"), k.at(0, 0.1D, 0), 0.4D, 8, 0.04D, 0.06D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.6D);
        }
        if (k.at(4) || k.at(10) || k.at(16)) {
            Vec3 claw = CueKit.turn(new Vec3(0.3D, 0, 0), k.age() * 77.0D);
            k.cone(k.brush("adapt:dirt_clod"), k.at(claw.x(), 0.1D, claw.z()), claw.add(0, 1.0D, 0), 25.0D, 3, 0.1D, 0.2D);
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.zombie.ambient", 0.4D, 0.6D);
        }
    }

    /** The takeoff: a burst of soil at the feet and one short dust ring. */
    private static void groundHeave(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:dirt_clod"), k.at(0, 0.2D, 0), 0.3D, 10, 0.12D, true);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.5D);
        }
        shock(k, k.brush("adapt:dustwave"), 1, 3, 0.6D, 1.6D, 0.03D);
    }

    /** Three rising notes as the haste tier goes up. */
    private static void hasteTier(CueKit k) {
        for (int note = 0; note < 3; note++) {
            if (k.at(note * 2)) {
                k.sound("minecraft:block.note_block.chime", 0.5D, 1.0D + 0.25D * note);
            }
        }
    }

    /** A crack runs forward along the slam line, with a small spout at its tip. */
    private static void landshaperSlam(CueKit k) {
        Vec3 heading = k.heading();
        int length = Math.max(2, Math.min(16, k.integer("length", 8)));
        if (k.at(0)) {
            k.cone(k.brush("adapt:rock_chip"), k.at(0, 0.1D, 0), Vec3.UP, 70.0D, 6, 0.15D, 0.3D);
            k.sound("minecraft:entity.generic.explode", 0.3D, 1.6D);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.5D);
        }
        int reach = Math.min(length, k.age() + 1);
        if (k.age() < length) {
            Vec3 tip = k.at(0, 0.05D, 0).add(heading.multiply(reach));
            k.cone(k.brush("adapt:dirt_clod"), tip, Vec3.UP, 25.0D, 2, 0.18D, 0.28D);
            if (k.every(3)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.5D, 0.6D + 0.04D * k.age());
            }
        }
    }

    /** The tool switches with a click, silent when the player turned the sounds off. */
    private static void omniMode(CueKit k) {
        if (k.at(0) && !k.flag("quiet")) {
            k.sound("minecraft:block.chain.place", 0.4D, 1.6D);
        }
    }

    /** The soil gives way under the caught mob in a closing funnel. */
    private static void pitSnare(CueKit k) {
        if (k.during(0, 3)) {
            k.ring(k.brush("adapt:dirt_clod"), k.at(0, 0.1D - 0.1D * k.age(), 0), 0.8D - 0.15D * k.age(), 10 - 2 * k.age(), -0.06D, -0.08D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.7D, 0.6D);
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.4D, 0.8D);
        }
    }

    /** Roots lash up round the target as it is rooted. */
    private static void rootedLaunch(CueKit k) {
        if (k.during(0, 3)) {
            k.ring(k.brush("adapt:sprout"), k.at(0, 0.25D * k.age(), 0), 0.9D - 0.15D * k.age(), 8, -0.05D, 0.05D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.6D);
            k.sound("minecraft:block.vine.step", 0.5D, 0.8D);
        }
    }

    /** A ripple runs from the dig to the ore at sonar speed; the ore pings when it arrives. */
    private static void seismicPing(CueKit k) {
        Vec3 target = k.vector("target", k.anchor());
        Rgb color = k.color("color", ORE);
        double speed = Math.max(0.1D, k.number("speed", 0.8D));
        Vec3 path = target.subtract(k.anchor());
        double distance = path.length();
        int arrive = (int) Math.ceil(distance / speed);
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bell", 0.5D, 1.2D);
        }
        if (k.age() < arrive && distance > 1.0E-3D && k.every(2)) {
            Vec3 at = k.anchor().add(path.multiply(Math.min(1.0D, k.age() * speed / distance)));
            k.disc(k.dust(color, 0.9F).always(), at, path, 0.3D, 6, 0.0D, 0.0D);
        }
        if (k.at(arrive)) {
            k.sphere(k.brush("adapt:ore_glint").tint(color).always(), target, 0.6D, 8, 0.0D, false);
            k.sound(Id.minecraft("block.note_block.bell"), target, 0.7D, Math.max(0.6D, 1.9D - distance * 0.04D));
        }
    }

    /** A short soil geyser at the shaft mouth on the spring. */
    private static void shaftSpring(CueKit k) {
        if (k.during(0, 2)) {
            k.cone(k.brush("adapt:dirt_clod"), k.at(0, 0.1D, 0), Vec3.UP, 12.0D, 4, 0.35D, 0.5D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.piston.extend", 0.5D, 0.8D);
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.8D);
        }
    }

    /** The shield dome flashes where the glancing shot lands. */
    private static void shieldFoxhole(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:impact_ring"), k.anchor(), 0.8D, 10, 0.0D, true);
            k.sound("minecraft:item.shield.block", 0.6D, 0.8D);
        }
    }

    /** Dirt sinks in round the dragged mob; at the hole it bursts back up. */
    private static void sinkhole(CueKit k) {
        if (k.flag("rise")) {
            if (k.at(0)) {
                k.cone(k.brush("adapt:dirt_clod"), k.anchor(), Vec3.UP, 30.0D, 6, 0.2D, 0.32D);
                k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.7D);
            }
            return;
        }
        if (k.during(0, 3)) {
            k.ring(k.brush("adapt:dirt_clod"), k.at(0, 0.1D - 0.08D * k.age(), 0), 1.0D - 0.2D * k.age(), 8, -0.05D, -0.06D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.6D, 0.6D);
        }
    }

    /** A sonar shell sweeps out at scan speed in the ore colour, with a ping on release. */
    private static void sonar(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 8.0D));
        double speed = Math.max(0.1D, k.number("speed", 0.8D));
        Rgb color = k.color("color", ORE);
        double shell = (k.age() + 1) * speed;
        if (shell <= radius && k.every(3)) {
            k.ring(k.dust(color, 0.7F), k.at(0.0D, 0.08D, 0.0D), shell, Math.min(24, 8 + (int) (shell * 2.0D)), 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bell", 0.6D, 0.8D);
            k.sound("minecraft:block.sculk_sensor.clicking", 0.4D, 1.4D);
        }
    }

    /** The find pops out of the block top with a brush puff and a glint, brighter on a rare roll. */
    private static void treasure(CueKit k) {
        boolean rare = k.flag("rare");
        if (k.at(0)) {
            k.cone(k.brush("adapt:sand_grain"), k.anchor(), Vec3.UP, 45.0D, 4, 0.05D, 0.12D);
            k.sound("minecraft:item.brush.brushing.gravel.complete", 0.6D, 1.0D);
        }
        if (k.at(5)) {
            k.sphere(k.brush("adapt:xp_glint"), k.at(0, 0.6D, 0), 0.1D, rare ? 10 : 5, 0.1D, false);
            k.sound("adapt:excavation.treasure", rare ? 0.9D : 0.6D, 1.0D);
        }
    }

    /** The clod's potion bursts: glass shards and one ring of the potion's colour. */
    private static void potionSplash(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.dust(Rgb.of(0xD8F0F8), 0.6F), k.anchor(), 0.15D, 6, 0.2D, false);
            k.sound("minecraft:block.glass.break", 0.6D, 1.2D);
        }
        if (k.at(2)) {
            k.ring(k.dust(k.color("tint", Rgb.of(0x8A4AB0)), 1.2F), k.at(0, -0.6D, 0), 0.6D, 10, 0.02D, 0.01D);
        }
    }

    /** A rune or book breaks out of the soil with a chime. */
    private static void runeSurface(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:dirt_clod"), k.at(0, -0.1D, 0), 0.35D, 6, 0.06D, 0.1D);
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 1.0D);
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
        }
    }

    /** Spent stacks burst off the mob as a dirt shove toward where it is pushed. */
    private static void trenchShove(CueKit k) {
        int stacks = Math.max(1, k.integer("stacks", 1));
        if (k.at(0)) {
            k.cone(k.brush("adapt:dirt_clod"), k.anchor(), k.heading(), 35.0D, 3 + stacks, 0.1D, 0.25D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.3D);
        }
    }
}
