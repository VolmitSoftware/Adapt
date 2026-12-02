package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Excavation's smaller beats: tool strain, shaft ends, finds, OMNI changes and clod follow-ups. */
final class ExcavationHitCues {
    private ExcavationHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tool_strain", 2, ExcavationHitCues::toolStrain);
        cues.cue("shaft_floor", 2, ExcavationHitCues::shaftFloor);
        cues.cue("shaft_dig", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:item.shovel.flatten", 0.4D, k.number("pitch", 1.0D)));
        cues.cue("drop_catch", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:entity.item.pickup", 0.3D, 1.4D));
        cues.cue("drop_overflow", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:block.dispenser.fail", 0.4D, 1.0D));
        cues.cue("grave_soul", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:block.soul_sand.break", 0.5D, 0.8D));
        cues.cue("bone_unearth", 2, ExcavationHitCues::boneUnearth);
        cues.cue("sonar_fizzle", 2, ExcavationHitCues::sonarFizzle);
        cues.cue("omni_split", 2, ExcavationHitCues::omniSplit);
        cues.cue("omni_merge", 2, ExcavationHitCues::omniMerge);
        cues.cue("grade_settle", 2, ExcavationHitCues::gradeSettle);
        cues.cue("barb_shred", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:item.armor.equip_chain", 0.6D, 0.7D));
        cues.cue("focused_strike", 2, ExcavationHitCues::focusedStrike);
        cues.cue("ender_lift", 2, ExcavationHitCues::enderLift);
        cues.cue("clod_ricochet", 6, ExcavationHitCues::clodRicochet);
        cues.cue("mud_splat", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:block.mud.place", 0.6D, 0.9D));
        cues.cue("plague_seep", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:entity.slime.squish_small", 0.5D, 0.6D));
        cues.cue("grave_return", 2, ExcavationHitCues::graveReturn);
    }

    private static CueKit.Brush soil(CueKit k) {
        Id block = k.id("block", null);
        return block != null ? k.block(block) : k.brush("adapt:dirt_clod");
    }

    /** Where a held tool's head sits for a player facing {@code facing}, from the feet anchor. */
    private static Vec3 toolHead(CueKit k, Vec3 facing) {
        return k.anchor().add(facing.multiply(0.55D)).add(CueKit.side(facing).multiply(-0.3D)).add(0.0D, 1.1D, 0.0D);
    }

    /** A worn tool strains: a hairline crack star at its head with the server's warning sound. */
    private static void toolStrain(CueKit k) {
        if (k.at(0)) {
            Vec3 facing = k.heading();
            Vec3 head = toolHead(k, facing);
            CueMotifs.star(k, k.brush("adapt:steel_spark", "minecraft:crit"), head, facing, 5, 0.22D, 2);
            Id sound = k.id("sound", null);
            if (sound != null) {
                k.sound(sound, head, 0.4D, k.number("pitch", 1.0D));
            }
        }
    }

    /** The shaft bottoms out: its rim caves in once with a thud. */
    private static void shaftFloor(CueKit k) {
        if (k.at(0)) {
            k.ring(soil(k), k.at(0, 0.1D, 0), 0.7D, 8, -0.08D, 0.02D);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.6D);
        }
    }

    /** Bones spit up from a burial; anything else is a chime. */
    private static void boneUnearth(CueKit k) {
        if (k.at(0)) {
            if (k.flag("bony")) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), Vec3.UP, 35.0D, 4, 0.15D, 0.28D);
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.0D);
            } else {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.4D);
            }
        }
    }

    /** The scan is not ready or found nothing: a low note, nothing drawn. */
    private static void sonarFizzle(CueKit k) {
        if (k.at(0)) {
            if (k.flag("failed")) {
                k.sound("minecraft:block.note_block.hat", 0.4D, 0.65D);
            } else {
                k.sound("minecraft:block.note_block.bass", 0.5D, 1.0D);
            }
        }
    }

    /** The merged tool comes apart in a puff of chips at the hand. */
    private static void omniSplit(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.brush("adapt:rock_chip", "minecraft:crit"), toolHead(k, k.heading()), 4, 0.3D, 0.04D);
            k.sound("minecraft:block.chain.break", 0.4D, 1.4D);
            k.sound("minecraft:item.trident.return", 0.3D, 1.2D);
        }
    }

    /** Two tools lock together with a gear flash at the hand. */
    private static void omniMerge(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:gear_spark", "minecraft:electric_spark"), toolHead(k, k.heading()), 0.05D, 6, 0.08D, false);
            k.sound("minecraft:block.anvil.use", 0.4D, 1.4D);
        }
    }

    /** The grade settles flat in one dust sweep over its area. */
    private static void gradeSettle(CueKit k) {
        if (k.at(0)) {
            double hx = Math.max(0.5D, k.number("hx", 2.0D));
            double hz = Math.max(0.5D, k.number("hz", 2.0D));
            k.disc(k.brush("adapt:sand_grain", "minecraft:cloud"), k.anchor(), Vec3.UP, Math.min(hx, hz), 12, 0.02D, 0.0D);
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.9D);
        }
    }

    /** A focused strike: an impact ring snaps out at the struck point with a crit. */
    private static void focusedStrike(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), Vec3.ZERO);
            k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.8D);
        }
    }

    /** The shaft lifts its digger: one ender ring at the floor as the rise starts. */
    private static void enderLift(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("minecraft:reverse_portal"), k.at(0, 0.1D, 0), 0.6D, 10, -0.04D, 0.02D);
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.2D);
        }
    }

    /** A clod ricochets: a chip streak skips in a low arc from one target to the next. */
    private static void clodRicochet(CueKit k) {
        Vec3 span = k.vector("span", Vec3.ZERO);
        if (k.during(0, 3)) {
            for (int i = 0; i < 3; i++) {
                double t = (k.age() * 3 + i) / 12.0D;
                Vec3 at = k.anchor().add(span.multiply(t)).add(0.0D, 0.8D * t * (1.0D - t), 0.0D);
                k.point(k.brush("adapt:rock_chip", "minecraft:crit"), at, Vec3.ZERO);
            }
        }
        if (k.at(4)) {
            k.scatter(k.brush("adapt:dirt_clod", "minecraft:crit"), k.anchor().add(span), 4, 0.15D, 0.06D);
            k.sound("minecraft:block.gravel.hit", 0.6D, 1.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.hit", 0.6D, 1.4D);
        }
    }

    /** A risen servant goes back down: soil closes round its feet once. */
    private static void graveReturn(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:dirt_clod", "minecraft:ash"), k.at(0, 0.1D, 0), 0.6D, 8, -0.04D, 0.03D);
            k.sound("minecraft:block.rooted_dirt.place", 0.7D, 0.6D);
        }
    }
}
