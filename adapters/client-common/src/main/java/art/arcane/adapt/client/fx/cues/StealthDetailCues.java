package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth's smaller beats: backstabs, ghost plates, decoy hits and lures, sight, snatches and the pair abilities' procs.
 * Drawn-toward cues read {@code dx}, {@code dy}, {@code dz} as the offset from the anchor to the other end.
 */
final class StealthDetailCues {
    private static final Rgb SHADE = new Rgb(72, 58, 112);
    private static final Rgb GHOST = new Rgb(196, 208, 232);
    private static final Rgb STEEL = new Rgb(206, 210, 220);
    private static final Rgb ENDER = new Rgb(156, 84, 206);
    private static final Rgb SIGIL = new Rgb(138, 26, 52);
    private static final Rgb ARCANE = new Rgb(168, 128, 236);
    private static final Rgb EMBER = new Rgb(236, 120, 40);
    private static final double BODY = 1.8D;

    private StealthDetailCues() {
    }

    static void register(CueSet cues) {
        cues.cue("backstab", 10, StealthDetailCues::backstab);
        cues.cue("silent_five", 12, StealthDetailCues::silentFive);
        cues.cue("stare_ward", 14, StealthDetailCues::stareWard);
        cues.cue("ghost_break", 12, StealthDetailCues::ghostBreak);
        cues.cue("ghost_charged", 10, StealthDetailCues::ghostCharged);
        cues.cue("ghost_gather", 8, StealthDetailCues::ghostGather);
        cues.cue("decoy_flinch", 10, StealthDetailCues::decoyFlinch);
        cues.cue("decoy_lure", 10, StealthDetailCues::decoyLure);
        cues.cue("owner_trail", 6, StealthDetailCues::ownerTrail);
        cues.cue("sight_open", 9, StealthDetailCues::sightOpen);
        cues.cue("sight_close", 10, StealthDetailCues::sightClose);
        cues.cue("snatch_radius", 14, StealthDetailCues::snatchRadius);
        cues.cue("snatch_haul", 10, StealthDetailCues::snatchHaul);
        cues.cue("sneak_start", 10, StealthDetailCues::sneakStart);
        cues.cue("death_mark_burn", 16, StealthDetailCues::deathMarkBurn);
        cues.cue("umbral_enter", 16, StealthDetailCues::umbralEnter);
        cues.cue("snatch_glint", 12, StealthDetailCues::snatchGlint);
        cues.cue("golem_wrap", 16, StealthDetailCues::golemWrap);
        cues.cue("lava_cool", 12, StealthDetailCues::lavaCool);
        cues.cue("enchant_lift", 18, StealthDetailCues::enchantLift);
        cues.cue("golem_stow", 12, StealthDetailCues::golemStow);
        cues.cue("pearl_land", 14, StealthDetailCues::pearlLand);
        cues.cue("pin_pick", 10, StealthDetailCues::pinPick);
        cues.cue("disassemble", 16, StealthDetailCues::disassemble);
        cues.cue("running_snatch", 8, StealthDetailCues::runningSnatch);
        cues.cue("decoy_reflect", 10, StealthDetailCues::decoyReflect);
        cues.cue("guard_discharge", 10, StealthDetailCues::guardDischarge);
        cues.cue("decoy_scorch", 12, StealthDetailCues::decoyScorch);
        cues.cue("mound_pack", 14, StealthDetailCues::moundPack);
        cues.cue("mound_crumble", 18, StealthDetailCues::moundCrumble);
    }

    /** The far end of a drawn-toward cue: the anchor plus the {@code dx}, {@code dy}, {@code dz} offset. */
    private static Vec3 reach(CueKit k) {
        return k.anchor().add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        double length = vector.length();
        return length < 1.0E-4D ? fallback : vector.multiply(1.0D / length);
    }

    /** Unit vector from the anchor toward the far end, or the heading when both ends meet. */
    private static Vec3 toward(CueKit k) {
        return unit(reach(k).subtract(k.anchor()), k.heading());
    }

    /** A point on a level circle of {@code radius} around {@code center} at {@code degrees}. */
    private static Vec3 around(Vec3 center, double radius, double degrees) {
        double angle = Math.toRadians(degrees);
        return center.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
    }

    /** A thrust through the target: a puncture closing on the entry side, steel spraying out of the far side. */
    private static void backstab(CueKit k) {
        Vec3 center = k.anchor();
        Vec3 thrust = unit(k.vector("direction", k.heading()), k.heading());
        double strength = Math.min(1.0D, Math.max(0.3D, (k.number("multiplier", 1.5D) - 1.0D) / 1.5D));
        Vec3 entry = center.subtract(thrust.multiply(0.3D));
        Vec3 exit = center.add(thrust.multiply(0.3D));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 0.9D);
            k.sound("minecraft:item.trident.hit", 0.4D, 1.4D);
            k.disc(k.brush("adapt:ink"), entry, thrust, 0.32D, 10, -0.07D, 0.0D);
            k.line(k.brush("adapt:shade_ribbon").tint(SHADE), entry.subtract(thrust.multiply(0.6D)), exit, 6,
                    thrust.multiply(0.03D));
        }
        if (k.at(1)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), exit, thrust, 24.0D,
                    (int) Math.round(6 + 10 * strength), 0.2D, 0.45D + 0.2D * strength);
        }
        if (k.at(2) && strength >= 0.5D) {
            k.sound("minecraft:block.sculk_shrieker.shriek", 0.2D, 1.8D);
            k.arc(k.brush("adapt:shade").tint(SHADE), center, thrust, 0.7D, 150.0D, k.count(12), 0.05D, 0.0D);
        }
        if (k.during(2, 8) && k.every(2)) {
            int drops = k.count(2, k.envelope(1, 4));
            for (int i = 0; i < drops; i++) {
                k.point(k.brush("adapt:ink"), exit.add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)),
                        new Vec3(0.0D, -0.02D, 0.0D));
            }
        }
    }

    /** Five shade marks wheel around the player and close in on the chest, ending in an ink ring at the feet. */
    private static void silentFive(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 chest = feet.add(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.cast_spell", 0.5D, 1.2D);
            k.sound("minecraft:block.beacon.power_select", 0.4D, 1.5D);
        }
        if (k.during(0, 8)) {
            double radius = 1.2D * (1.0D - CueMotifs.easeOut(k.age() / 9.0D)) + 0.12D;
            for (int i = 0; i < 5; i++) {
                double degrees = i * 72.0D + k.age() * 38.0D;
                Vec3 mark = around(chest, radius, degrees).add(0.0D, Math.sin(Math.toRadians(degrees * 2.0D)) * 0.15D, 0.0D);
                k.point(k.brush("adapt:umbra_wisp").tint(SHADE), mark, Vec3.ZERO);
                if (k.every(2)) {
                    k.point(k.brush("adapt:shade").tint(SHADE), around(chest, radius + 0.1D, degrees - 20.0D), new Vec3(0.0D, 0.01D, 0.0D));
                }
            }
        }
        if (k.at(9)) {
            k.sound("minecraft:particle.soul_escape", 0.8D, 0.7D);
            k.ring(k.brush("adapt:ink"), feet.add(0.0D, 0.05D, 0.0D), 0.25D, 16, 0.16D, 0.0D);
            k.sphere(k.brush("adapt:afterimage"), chest, 0.2D, 8, 0.08D, false);
        }
    }

    /** A veil pane forms between the eyes and the enderman, takes its stare, cracks and sheds shards. */
    private static void stareWard(CueKit k) {
        Vec3 eye = k.anchor();
        Vec3 stare = reach(k);
        Vec3 facing = toward(k);
        Vec3 pane = eye.add(facing.multiply(0.8D));
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.stare", 0.35D, 1.5D);
            k.disc(k.brush("adapt:umbra_wisp").tint(SHADE), pane, facing, 0.45D, 14, -0.01D, 0.0D);
        }
        if (k.during(0, 3)) {
            double head = (k.age() + 1) / 4.0D;
            Vec3 from = stare.add(pane.subtract(stare).multiply(Math.max(0.0D, head - 0.35D)));
            Vec3 to = stare.add(pane.subtract(stare).multiply(head));
            k.line(k.brush("adapt:pocket_rift", "minecraft:portal").tint(ENDER), from, to, 5, Vec3.ZERO);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.glass.break", 0.2D, 2.0D);
            CueMotifs.star(k, k.brush("adapt:shade").tint(SHADE), pane, facing, 6, 0.5D, 3);
            k.cone(k.brush("adapt:pocket_rift", "minecraft:reverse_portal").tint(ENDER), pane, facing, 35.0D, 5, 0.05D, 0.15D);
        }
        if (k.during(4, 12) && k.every(2)) {
            int shards = k.count(3, k.envelope(1, 6));
            for (int i = 0; i < shards; i++) {
                Vec3 spot = pane.add(CueKit.side(facing).multiply(k.gauss(0.25D))).add(0.0D, k.gauss(0.2D), 0.0D);
                k.point(k.brush("adapt:ink"), spot, facing.multiply(-0.01D).add(0.0D, -0.03D, 0.0D));
            }
        }
    }

    /** The plates crack where the hit lands and fly off the far side; the rest of the shell caves in. */
    private static void ghostBreak(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 blow = unit(CueKit.flat(k.vector("direction", k.heading())), k.heading());
        double radius = k.number("radius", 1.0D);
        Vec3 struck = chest.subtract(blow.multiply(Math.min(0.6D, radius * 0.45D)));
        CueKit.Brush plate = k.brush("adapt:afterimage").tint(GHOST);
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.5D, 0.8D);
            CueMotifs.star(k, plate, struck, blow, 7, 0.6D, 3);
            k.cone(plate, chest, blow, 40.0D, 10, 0.18D, 0.38D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
            k.ring(k.brush("adapt:umbra_wisp").tint(GHOST), chest, Math.max(0.5D, radius * 0.8D), 12, -0.06D, -0.02D);
        }
        if (k.during(3, 10) && k.every(2)) {
            int falling = k.count(3, k.envelope(1, 6));
            for (int i = 0; i < falling; i++) {
                k.point(plate, chest.add(blow.multiply(0.4D + k.random().nextDouble() * 0.5D)).add(k.gauss(0.2D), k.gauss(0.2D), k.gauss(0.2D)),
                        blow.multiply(0.03D).add(0.0D, -0.05D, 0.0D));
            }
        }
    }

    /** The plates lock: a pale band slides from the head down to the waist and tightens, a glint on each shoulder. */
    private static void ghostCharged(CueKit k) {
        Vec3 feet = k.anchor();
        CueKit.Brush plate = k.brush("adapt:afterimage").tint(GHOST);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.8D);
        }
        if (k.during(0, 5)) {
            double t = k.age() / 5.0D;
            k.ring(plate, feet.add(0.0D, 1.9D - 0.9D * CueMotifs.easeOut(t), 0.0D), 0.62D - 0.2D * t, 10, -0.01D, 0.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:item.armor.equip_iron", 0.25D, 1.6D);
            Vec3 side = CueKit.side(k.heading());
            k.point(k.brush("adapt:xp_glint", "minecraft:end_rod").tint(GHOST), feet.add(side.multiply(0.32D)).add(0.0D, 1.45D, 0.0D), Vec3.ZERO);
            k.point(k.brush("adapt:xp_glint", "minecraft:end_rod").tint(GHOST), feet.subtract(side.multiply(0.32D)).add(0.0D, 1.45D, 0.0D), Vec3.ZERO);
        }
    }

    /** Pale motes drift in from just off the body and settle onto it, more of them as the plating nears full. */
    private static void ghostGather(CueKit k) {
        Vec3 chest = k.anchor();
        if (k.at(0)) {
            int motes = 1 + (int) Math.round(2.0D * Math.max(0.0D, Math.min(1.0D, k.number("share", 0.5D))));
            for (int i = 0; i < motes; i++) {
                double degrees = k.random().nextDouble() * 360.0D;
                Vec3 start = around(chest, 0.75D, degrees).add(0.0D, k.gauss(0.35D), 0.0D);
                k.point(k.brush("adapt:afterimage").tint(GHOST), start, chest.subtract(start).multiply(0.09D));
            }
        }
    }

    /** The decoy takes a blow: shade knocked off the struck side, a ripple through the figure, a lagging afterimage. */
    private static void decoyFlinch(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 push = unit(CueKit.flat(k.vector("direction", k.heading())), k.heading());
        if (k.at(0)) {
            k.sound("minecraft:entity.player.hurt", 0.6D, 1.2D);
            k.cone(k.brush("adapt:shade").tint(SHADE), chest, push, 30.0D, 8, 0.08D, 0.2D);
            k.disc(k.brush("adapt:ink"), chest.subtract(push.multiply(0.3D)), push, 0.25D, 8, 0.1D, 0.0D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.3D, 1.4D);
            k.ring(k.brush("adapt:umbra_wisp").tint(SHADE), chest.add(0.0D, -0.3D, 0.0D), 0.3D, 10, 0.12D, 0.0D);
        }
        if (k.during(2, 6) && k.every(2)) {
            CueMotifs.silhouette(k, k.brush("adapt:afterimage").tint(SHADE),
                    chest.add(0.0D, -1.2D, 0.0D).subtract(push.multiply(0.2D + 0.05D * k.age())), 4, push.multiply(-0.01D));
        }
    }

    /** A shade thread runs from the mob's eyes to the decoy, and an ink ring blooms where it lands. */
    private static void decoyLure(CueKit k) {
        Vec3 eye = k.anchor();
        Vec3 decoy = reach(k);
        Vec3 path = decoy.subtract(eye);
        if (k.during(0, 4)) {
            double head = (k.age() + 1) / 5.0D;
            double tail = Math.max(0.0D, head - 0.4D);
            k.line(k.brush("adapt:shade_ribbon").tint(SHADE), eye.add(path.multiply(tail)), eye.add(path.multiply(head)), 5,
                    Vec3.ZERO);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.25D, 1.6D);
            k.disc(k.brush("adapt:ink"), decoy, unit(path, Vec3.UP), 0.2D, 8, 0.1D, 0.0D);
        }
        if (k.during(5, 9) && k.every(2)) {
            k.point(k.brush("adapt:umbra_wisp").tint(SHADE), decoy.add(k.gauss(0.15D), k.gauss(0.2D), k.gauss(0.15D)),
                    new Vec3(0.0D, 0.015D, 0.0D));
        }
    }

    /** The hidden owner's heels: a faint shade smudge pressed into the ground, a wisp curling off now and then. */
    private static void ownerTrail(CueKit k) {
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            int smudges = Math.max(1, Math.min(3, k.integer("count", 2) / 2));
            double spread = Math.min(0.3D, k.number("spread", 0.15D));
            int total = k.count(smudges);
            for (int i = 0; i < total; i++) {
                k.point(k.brush("adapt:shade").tint(SHADE), feet.add(k.gauss(spread), 0.02D, k.gauss(spread)),
                        new Vec3(k.gauss(0.005D), -0.004D, k.gauss(0.005D)));
            }
        }
        if (k.at(2) && k.random().nextInt(3) == 0) {
            k.point(k.brush("adapt:umbra_wisp").tint(SHADE), feet.add(k.gauss(0.1D), 0.1D, k.gauss(0.1D)), new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    /** The eyes open to the dark: a sculk click and a faint ender eye whistle. */
    private static void sightOpen(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.4D, 1.3D);
            k.sound("minecraft:entity.ender_eye.launch", 0.25D, 1.6D);
        }
    }

    /** The dark sight lets go: a low sculk click. */
    private static void sightClose(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.3D, 0.7D);
        }
    }

    /** The snatch radius drawn once: a faint shade ring running out along the ground and settling at its edge. */
    private static void snatchRadius(CueKit k) {
        Vec3 ground = k.anchor().add(0.0D, 0.06D, 0.0D);
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        int points = (int) Math.round(Math.min(40.0D, 6.0D * radius));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 1.5D);
            k.ring(k.brush("adapt:ink"), ground, 0.3D, 8, 0.05D, 0.0D);
        }
        if (k.during(0, 6)) {
            double reachNow = 0.3D + (radius - 0.3D) * CueMotifs.easeOut((k.age() + 1) / 7.0D);
            k.ring(k.brush("adapt:shade").tint(SHADE), ground, reachNow, k.count(points / 2), 0.0D, 0.0D);
        }
        if (k.during(7, 12) && k.every(2)) {
            k.ring(k.brush("adapt:shade").tint(SHADE), ground, radius, k.count(points, 1.0D - (k.age() - 7) / 6.0D), -0.005D, 0.004D);
        }
    }

    /** A big haul: shade winds into the chest from all sides and a pickup glint closes it. */
    private static void snatchHaul(CueKit k) {
        Vec3 chest = k.anchor();
        int haul = Math.max(4, Math.min(12, k.integer("count", 4)));
        if (k.during(0, 4)) {
            double radius = 0.9D * (1.0D - k.age() / 5.0D) + 0.1D;
            k.spiral(k.brush("adapt:shade").tint(SHADE), chest.add(0.0D, -0.4D, 0.0D), Vec3.UP, radius, 0.8D, 0.75D,
                    haul / 2 + 2, k.age() * 70.0D, 0.0D, -0.04D);
        }
        if (k.at(5)) {
            k.sound("minecraft:entity.item.pickup", 0.35D, 0.8D);
            k.scatter(k.brush("adapt:xp_glint", "minecraft:enchant").tint(SHADE), chest, 3, 0.12D, 0.0D);
        }
    }

    /** Settling into the low walk: a soft soul breath and a low swish. The detection eye on the HUD does the rest. */
    private static void sneakStart(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:particle.soul_escape", k.number("volume", 0.6D), k.number("pitch", 1.0D));
            k.sound("minecraft:item.trident.riptide_1", 0.3D, 1.4D);
        }
    }

    /** The execution sigil flashes over the head, collapses down into the body, and the soul burns up out of it. */
    private static void deathMarkBurn(CueKit k) {
        Vec3 chest = k.anchor();
        double crown = Math.max(0.6D, k.number("height", 1.6D) - 1.0D) + 0.5D;
        CueKit.Brush sigil = k.brush("adapt:rune_line", "minecraft:enchant").tint(SIGIL);
        if (k.at(0)) {
            k.sound("minecraft:block.sculk_catalyst.bloom", 0.6D, 0.8D);
            k.ring(sigil, chest.add(0.0D, crown, 0.0D), 0.45D, 12, 0.0D, 0.0D);
            CueMotifs.star(k, sigil, chest.add(0.0D, crown, 0.0D), Vec3.UP, 5, 0.4D, 2);
        }
        if (k.during(1, 5)) {
            double t = k.age() / 5.0D;
            k.ring(k.dust(SIGIL, 0.9F), chest.add(0.0D, crown * (1.0D - t), 0.0D), 0.45D * (1.0D - 0.6D * t), 10, 0.0D, -0.02D);
        }
        if (k.at(6)) {
            k.sound("minecraft:particle.soul_escape", 0.9D, 0.6D);
            k.sphere(k.dust(new Rgb(28, 18, 34), 1.1F), chest, 0.25D, 10, 0.12D, false);
        }
        if (k.during(6, 14) && k.every(2)) {
            k.point(k.brush("adapt:soul_wisp", "minecraft:sculk_soul"), chest.add(k.gauss(0.15D), 0.2D, k.gauss(0.15D)),
                    new Vec3(k.gauss(0.01D), 0.06D, k.gauss(0.01D)));
        }
    }

    /** Going umbral: shade pours down off the body into an ink pool, leaving fading copies of the figure behind. */
    private static void umbralEnter(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 feet = chest.add(0.0D, -1.0D, 0.0D);
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.6D, 0.6D);
            k.ring(k.brush("adapt:shade").tint(SHADE), chest.add(0.0D, 0.7D, 0.0D), 0.35D, 10, 0.02D, -0.12D);
        }
        if (k.during(1, 5)) {
            k.ring(k.brush("adapt:shade").tint(SHADE), chest.add(0.0D, 0.6D - 0.35D * k.age(), 0.0D), 0.38D, 8, 0.0D, -0.06D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.sculk_sensor.clicking_stop", 0.4D, 0.5D);
            k.ring(k.brush("adapt:ink"), feet.add(0.0D, 0.05D, 0.0D), 0.25D, 12, 0.1D, 0.0D);
        }
        if (k.during(6, 14) && k.every(4)) {
            int copy = (k.age() - 6) / 4 + 1;
            CueMotifs.silhouette(k, k.brush("adapt:afterimage").tint(SHADE), feet.subtract(heading.multiply(0.45D * copy)),
                    5 - copy, Vec3.ZERO);
        }
    }

    /** Enchanted stacks land: glyphs lift in a slow turn around the chest and wink out into glints. */
    private static void snatchGlint(CueKit k) {
        Vec3 chest = k.anchor();
        int glyphs = Math.max(3, Math.min(8, 2 + k.integer("count", 2)));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.3D, 1.6D);
        }
        if (k.during(0, 6) && k.every(2)) {
            int ring = k.count(glyphs / 2 + 1);
            for (int i = 0; i < ring; i++) {
                double degrees = i * 360.0D / ring + k.age() * 30.0D;
                k.point(k.brush("adapt:glyph", "minecraft:enchant").tint(ARCANE), around(chest.add(0.0D, -0.4D + 0.12D * k.age(), 0.0D), 0.5D, degrees),
                        new Vec3(0.0D, 0.03D, 0.0D));
            }
        }
        if (k.at(8)) {
            k.scatter(k.brush("adapt:xp_glint", "minecraft:enchant").tint(ARCANE), chest.add(0.0D, 0.5D, 0.0D), 4, 0.25D, 0.0D);
        }
    }

    /** The golem draws the aggro: ink winds up its body in a tight spiral and a shade cloak settles over it. */
    private static void golemWrap(CueKit k) {
        Vec3 center = k.anchor();
        double height = Math.max(1.8D, k.number("height", 2.3D));
        Vec3 base = center.add(0.0D, -1.5D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.prepare_mirror", 0.5D, 0.8D);
            k.ring(k.brush("adapt:ink"), base.add(0.0D, 0.05D, 0.0D), 1.1D, 16, -0.08D, 0.0D);
        }
        if (k.during(1, 8)) {
            double t = k.age() / 8.0D;
            k.spiral(k.brush("adapt:shade").tint(SHADE), base, Vec3.UP, 0.85D, height * t + 0.2D, 1.2D * t + 0.2D, 5,
                    k.age() * 50.0D, 0.0D, -0.01D);
        }
        if (k.at(9)) {
            k.sound("minecraft:block.sculk_sensor.clicking_stop", 0.4D, 0.7D);
            k.sphere(k.brush("adapt:umbra_wisp").tint(SHADE), base.add(0.0D, height * 0.6D, 0.0D), 0.9D, 14, -0.03D, true);
        }
    }

    /** Burning stacks caught bare-handed: embers jump off the hand, then steam as the shade smothers them. */
    private static void lavaCool(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 look = unit(k.vector("direction", k.heading()), k.heading());
        Vec3 hand = chest.add(look.multiply(0.35D)).add(CueKit.side(look).multiply(-0.3D)).add(0.0D, -0.15D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.lava.pop", 0.4D, 1.4D);
            k.cone(k.brush("adapt:ember", "minecraft:small_flame").tint(EMBER), hand, Vec3.UP, 35.0D,
                    4 + Math.min(4, k.integer("count", 1)), 0.05D, 0.15D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            k.disc(k.brush("adapt:shade").tint(SHADE), hand, Vec3.UP, 0.18D, 8, -0.03D, 0.0D);
        }
        if (k.during(4, 10) && k.every(2)) {
            k.point(k.brush("minecraft:white_smoke", "minecraft:smoke"), hand.add(k.gauss(0.06D), 0.1D, k.gauss(0.06D)),
                    new Vec3(0.0D, 0.04D, 0.0D));
        }
    }

    /** The enchantment peels off the mob's gear: glyphs lift and hang, then stream to the thief. */
    private static void enchantLift(CueKit k) {
        Vec3 gear = k.anchor();
        Vec3 thief = reach(k);
        CueKit.Brush glyph = k.brush("adapt:glyph", "minecraft:enchant").tint(ARCANE);
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.7D);
            k.ring(glyph, gear, 0.45D, 10, 0.0D, 0.04D);
        }
        if (k.during(1, 4)) {
            k.ring(k.brush("adapt:rune_line", "minecraft:enchant").tint(ARCANE), gear.add(0.0D, 0.15D * k.age(), 0.0D),
                    0.5D - 0.05D * k.age(), 6, 0.0D, 0.0D);
        }
        if (k.during(5, 11) && k.every(2)) {
            int stream = k.count(3);
            for (int i = 0; i < stream; i++) {
                Vec3 start = gear.add(k.gauss(0.2D), 0.5D + k.gauss(0.1D), k.gauss(0.2D));
                k.point(glyph, start, thief.subtract(start).multiply(0.11D));
            }
        }
        if (k.at(14)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.3D);
            k.scatter(k.brush("adapt:xp_glint", "minecraft:enchant").tint(ARCANE), thief, 3, 0.15D, 0.0D);
        }
    }

    /** The overflow goes to the golem: rift motes swirl into its chest and the pocket closes. */
    private static void golemStow(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 0.4D, 0.0D);
        int items = Math.max(1, Math.min(6, k.integer("count", 2)));
        CueKit.Brush rift = k.brush("adapt:pocket_rift", "minecraft:portal");
        if (k.during(0, 6) && k.every(2)) {
            double radius = 0.8D - 0.11D * k.age();
            int motes = k.count(items + 1);
            for (int i = 0; i < motes; i++) {
                double degrees = i * 360.0D / motes + k.age() * 45.0D;
                Vec3 spot = around(chest, radius, degrees);
                k.point(rift, spot, chest.subtract(spot).multiply(0.15D));
            }
        }
        if (k.at(7)) {
            k.sound("minecraft:item.bundle.insert", 0.6D, 0.9D);
            k.disc(rift, chest, k.heading(), 0.2D, 8, -0.04D, 0.0D);
        }
    }

    /** The decoy arrives at the pearl's landing: a seam tears open, the figure steps out, and the seam seals. */
    private static void pearlLand(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 feet = chest.add(0.0D, -1.0D, 0.0D);
        Vec3 across = CueKit.side(toward(k));
        CueKit.Brush tear = k.brush("adapt:tear_edge", "minecraft:portal").tint(ENDER);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.3D);
        }
        if (k.during(0, 7)) {
            double open = k.age() <= 3 ? (k.age() + 1) / 4.0D : Math.max(0.0D, 1.0D - (k.age() - 3) / 4.0D);
            Vec3 half = new Vec3(0.0D, 1.0D * open, 0.0D);
            k.line(tear, chest.subtract(half), chest.add(half), 6, Vec3.ZERO);
            if (k.every(2)) {
                k.point(k.brush("adapt:pocket_rift", "minecraft:reverse_portal").tint(ENDER),
                        chest.add(across.multiply(k.gauss(0.1D))).add(0.0D, k.gauss(0.5D), 0.0D),
                        across.multiply(k.random().nextBoolean() ? 0.05D : -0.05D));
            }
        }
        if (k.at(8)) {
            k.ring(k.brush("adapt:shade").tint(SHADE), feet.add(0.0D, 0.05D, 0.0D), 0.3D, 10, 0.08D, 0.0D);
        }
    }

    /** A pinned mob's pocket picked: a hooked flick off the belt and shade tugged toward the thief. */
    private static void pinPick(CueKit k) {
        Vec3 belt = k.anchor();
        Vec3 pull = toward(k);
        if (k.at(0)) {
            k.sound("minecraft:item.bundle.remove_one", 0.5D, 1.3D);
            k.arc(k.brush("adapt:thread").tint(SHADE), belt, pull, 0.35D, 120.0D, 7, 0.0D, 0.02D);
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), belt, pull, 25.0D, 3, 0.08D, 0.15D);
        }
        if (k.during(1, 6) && k.every(2)) {
            k.point(k.brush("adapt:shade").tint(SHADE), belt.add(pull.multiply(0.2D * k.age())).add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)),
                    pull.multiply(0.08D));
        }
    }

    /** The weapon comes apart in the mob's grip: sparks pop from the joints and the pieces drop and bounce. */
    private static void disassemble(CueKit k) {
        Vec3 grip = k.anchor().add(0.0D, 0.1D, 0.0D);
        Vec3 thief = toward(k);
        if (k.at(0)) {
            k.sound("minecraft:block.iron_trapdoor.open", 0.3D, 1.8D);
            CueMotifs.star(k, k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), grip, thief, 5, 0.3D, 2);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.item.break", 0.35D, 1.6D);
            int pieces = k.count(5);
            for (int i = 0; i < pieces; i++) {
                k.point(k.brush("adapt:rock_chip", "minecraft:crit").tint(STEEL), grip.add(k.gauss(0.1D), 0.0D, k.gauss(0.1D)),
                        new Vec3(k.gauss(0.05D), 0.08D + k.random().nextDouble() * 0.06D, k.gauss(0.05D)));
            }
        }
        if (k.at(8)) {
            k.sound("minecraft:block.chain.fall", 0.25D, 1.4D);
        }
    }

    /** Stacks scooped at a run: a shade sweep reaching ahead and pulled back into the body along the stride. */
    private static void runningSnatch(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.arc(k.brush("adapt:shade").tint(SHADE), chest.add(0.0D, -0.5D, 0.0D), heading, 0.9D, 110.0D,
                    4 + Math.min(4, k.integer("count", 2)), -0.1D, 0.04D);
        }
        if (k.during(1, 4)) {
            CueMotifs.speedLines(k, k.brush("adapt:speedline", "minecraft:crit").tint(SHADE), chest.add(0.0D, -1.0D, 0.0D), heading, 2, 0.25D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.item.pickup", 0.3D, 1.5D);
        }
    }

    /** The shielded decoy turns the arrow back: a guard flare on the decoy and a streak that slams into the shooter. */
    private static void decoyReflect(CueKit k) {
        Vec3 guard = k.anchor();
        Vec3 shooter = reach(k);
        Vec3 path = shooter.subtract(guard);
        Vec3 along = unit(path, k.heading());
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.5D, 1.4D);
            k.disc(k.brush("adapt:afterimage").tint(SHADE), guard.add(along.multiply(0.4D)), along, 0.5D, 12, 0.06D, 0.0D);
        }
        if (k.during(0, 3)) {
            double head = (k.age() + 1) / 4.0D;
            Vec3 tip = guard.add(path.multiply(head));
            k.line(k.brush("adapt:speedline", "minecraft:crit").tint(STEEL), guard.add(path.multiply(Math.max(0.0D, head - 0.3D))), tip, 6,
                    along.multiply(0.05D));
        }
        if (k.at(4)) {
            k.sound(Id.minecraft("entity.arrow.hit"), shooter, 0.5D, 1.2D);
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), shooter, along.multiply(-1.0D), 50.0D, 8, 0.1D, 0.25D);
        }
    }

    /** The stored guard lets go in one blow: a ring per stack punched through the target in quick succession. */
    private static void guardDischarge(CueKit k) {
        Vec3 center = k.anchor();
        Vec3 blow = unit(k.vector("direction", k.heading()), k.heading());
        int stacks = Math.max(1, Math.min(5, k.integer("stacks", 1)));
        int beat = k.age();
        if (beat < stacks) {
            k.sound("minecraft:entity.player.attack.strong", 0.5D, 1.0D + 0.15D * beat);
            k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), center.add(blow.multiply(0.2D + 0.25D * beat)), Vec3.ZERO);
            k.disc(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), center.add(blow.multiply(0.2D + 0.25D * beat)), blow,
                    0.35D + 0.1D * beat, 8, 0.12D, 0.08D);
        }
        if (k.at(stacks + 1)) {
            k.cone(k.brush("adapt:shade").tint(SHADE), center, blow, 25.0D, 4 + stacks * 2, 0.15D, 0.3D);
        }
    }

    /** The decoy's fire bites back: flame licks up the attacker from the side it struck with. */
    private static void decoyScorch(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 toDecoy = unit(CueKit.flat(k.vector("direction", k.heading())), k.heading());
        Vec3 face = chest.add(toDecoy.multiply(0.35D));
        if (k.at(0)) {
            k.sound("minecraft:item.firecharge.use", 0.3D, 1.5D);
            k.cone(k.brush("adapt:ember", "minecraft:flame").tint(EMBER), face, toDecoy.multiply(-1.0D).add(0.0D, 0.8D, 0.0D), 30.0D, 6,
                    0.05D, 0.12D);
        }
        if (k.during(1, 7) && k.every(2)) {
            k.spiral(k.brush("minecraft:flame"), chest.add(0.0D, -0.9D, 0.0D), Vec3.UP, 0.4D, BODY * 0.8D, 0.5D, 3,
                    k.age() * 60.0D, 0.03D, 0.0D);
        }
        if (k.at(8)) {
            k.scatter(k.brush("adapt:ember", "minecraft:small_flame").tint(EMBER), chest.add(0.0D, 0.6D, 0.0D), 3, 0.2D, 0.02D);
        }
    }

    /** Grit lifts off the ground in two counter-turning bands that wind up the body, then settle with a shell pop. */
    private static void moundPack(CueKit k) {
        CueKit.Brush grit = k.block(k.id("block", null));
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            k.ring(grit, feet.add(0.0D, 0.05D, 0.0D), 1.1D, k.count(14), -0.12D, 0.02D);
            k.sound(k.id("sound", Id.minecraft("block.gravel.place")), feet, 0.9D, 0.8D);
        }
        if (k.during(1, 10)) {
            double rise = k.age() / 10.0D;
            double radius = 0.75D - rise * 0.35D;
            for (int band = 0; band < 2; band++) {
                double yaw = k.age() * 38.0D * (band == 0 ? 1.0D : -1.0D) + band * 180.0D;
                Vec3 at = feet.add(CueKit.turn(new Vec3(radius, 0.0D, 0.0D), yaw)).add(0.0D, rise * 1.8D, 0.0D);
                k.point(grit, at, new Vec3(0.0D, 0.04D, 0.0D));
            }
        }
        if (k.at(11)) {
            k.scatter(grit, feet.add(0.0D, 1.0D, 0.0D), k.count(8), 0.35D, 0.04D);
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 1.2D);
        }
    }

    /** The shell slumps top down: bands shed from the head first, then the heap spreads into a skirt at the feet. */
    private static void moundCrumble(CueKit k) {
        CueKit.Brush grit = k.block(k.id("block", null));
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.gravel.break")), feet, 1.0D, 0.75D);
        }
        if (k.during(0, 12) && k.every(2)) {
            double height = 1.8D - k.age() * 0.15D;
            k.ring(grit, feet.add(0.0D, height, 0.0D), 0.3D + k.age() * 0.02D, k.count(6), 0.06D, -0.08D);
        }
        if (k.at(12)) {
            k.ring(grit, feet.add(0.0D, 0.05D, 0.0D), 0.5D, k.count(16), 0.18D, 0.03D);
            k.sound("minecraft:block.sand.fall", 0.7D, 0.7D);
        }
    }
}
