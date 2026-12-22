package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Pickaxe mutation: Drill Lance, Shed Stone and Struck Rock. */
final class KineticsPairCuesPickaxe {
    static final int SETTLE = 8;
    static final int DRILL_TICKS = 14;
    static final int SHED_TICKS = 14;
    static final int STRUCK_TICKS = 12;
    private static final Id STONE = Id.minecraft("stone");
    private static final int DRILL_SLOTS = 12;
    private static final int SPOKES = 8;

    private KineticsPairCuesPickaxe() {
    }

    static void register(CueSet cues) {
        cues.cue("drill_lance", DRILL_TICKS, KineticsPairCuesPickaxe::drillLance);
        cues.cue("shed_stone", SHED_TICKS, KineticsPairCuesPickaxe::shedStone);
        cues.cue("struck_rock", STRUCK_TICKS, KineticsPairCuesPickaxe::struckRock);
    }

    /**
     * Drill Lance. A grey flash at the tunnel mouth, then the bore front runs down the heading: at each block it
     * passes, chips of the rock it cut spray back toward the player, with a rapid run of stone dig sounds.
     */
    static void drillLance(CueKit k) {
        Vec3 dir = level(k.vector("direction", null), k.heading());
        Id block = k.id("block", STONE);
        int length = Math.max(1, (int) Math.round(k.number("length", 6.0D)));
        int run = Math.max(1, DRILL_TICKS - SETTLE);
        Vec3 mouth = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.8D, 0.8D);
        }
        if (k.at(3) || k.at(6)) {
            k.sound("minecraft:block.deepslate.break", 0.5D, 0.9D);
        }
        MotionArt.impact(k, 0, mouth, 0.6D, 0, 4, SkillMaterial.PICKAXE_STONE.packed());
        for (int i = 1; i <= Math.min(length, DRILL_SLOTS); i++) {
            int start = (int) Math.floor((double) i * run / Math.min(length, DRILL_SLOTS));
            int age = k.age() - start;
            if (age < 0 || age > SETTLE) {
                continue;
            }
            Vec3 at = mouth.add(dir.multiply(1.0D + (double) i * length / Math.min(length, DRILL_SLOTS)));
            TradeArt.chipsOut(k, 10 + i * 3, at, dir.multiply(-1.0D), block,
                    TradeArt.Chips.thrown((int) Math.round(4 * k.nearCamera(at)), 0.22D), age, SETTLE);
        }
    }

    /**
     * Shed Stone. A grey and orange flash at the player's feet, then the stone skin peels off in a flat ring: chips of
     * the ground's own rock fly out along eight spokes to the radius while the ground heaves once under the player.
     * A stone break and the mace's ground smash layered.
     */
    static void shedStone(CueKit k) {
        Id block = k.id("block", STONE);
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 1.0D, 0.7D);
            k.sound("minecraft:item.mace.smash_ground", 0.7D, 1.0D);
        }
        MotionArt.impact(k, 0, ground.add(0.0D, 0.1D, 0.0D), 0.8D, 0, 4, SkillMaterial.PICKAXE_STONE.packed());
        MotionArt.crack(k, 1, ground, radius * 0.6D, 0, SHED_TICKS, SkillMaterial.KINETICS_IMPACT.packed());
        double share = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        TradeArt.heave(k, 2, ground, 0.5D + share * radius * 0.5D, 0.5D, 0.3D * Math.sin(share * Math.PI),
                k.envelope(1, 6) * k.firstPersonFade(ground), block);
        int chips = (int) Math.round(3 * k.nearCamera(ground.add(0.0D, 1.0D, 0.0D)));
        if (chips <= 0) {
            return;
        }
        for (int spoke = 0; spoke < SPOKES; spoke++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), spoke * 360.0D / SPOKES);
            TradeArt.chipsOut(k, 10 + spoke, ground.add(out.multiply(0.5D)).add(0.0D, 0.15D, 0.0D), out, block,
                    TradeArt.Chips.thrown(chips, 0.18D + radius * 0.07D), k.age(), SHED_TICKS);
        }
    }

    /**
     * Struck Rock. The spending hit: an orange flash and crack at the target's feet and clods of the rock under it
     * thrown up and out, with the mace's ground smash. Thinned near the player's own camera.
     */
    static void struckRock(CueKit k) {
        Id block = k.id("block", STONE);
        double radius = Math.max(1.0D, k.number("radius", 1.5D));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:item.mace.smash_ground", 0.9D, 0.9D);
            k.sound("minecraft:block.stone.break", 0.7D, 0.8D);
        }
        MotionArt.impact(k, 0, ground.add(0.0D, 0.1D, 0.0D), 0.7D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
        MotionArt.crack(k, 1, ground, radius, 0, STRUCK_TICKS, SkillMaterial.PICKAXE_STONE.packed());
        TradeArt.chipsOut(k, 2, ground.add(0.0D, 0.2D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.clods((int) Math.round(7 * k.nearCamera(ground)), 0.4D, 40.0D, 0.12D, 0.22D, ground.y(),
                        ground.y()), k.age(), STRUCK_TICKS);
    }

    private static Vec3 level(Vec3 direction, Vec3 fallback) {
        Vec3 dir = direction == null ? fallback : direction;
        Vec3 flat = dir == null ? new Vec3(0.0D, 0.0D, 1.0D) : dir.withY(0.0D);
        return flat.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.normalize();
    }
}
