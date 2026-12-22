package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Golemancy: Iron Steed's footfalls and trampled creatures, and Iron Ward's slam where a golem turns on
 * a pet's attacker and the hearts over a pet that heals beside one. Golemancy's iron and rune carry the golem, Taming's
 * hide carries the pet.
 */
final class TamingGolemancyCues {
    private static final int IRON = SkillMaterial.GOLEMANCY_IRON.packed();
    private static final int RUNE = SkillMaterial.GOLEMANCY_RUNE.packed();
    private static final int COPPER = SkillMaterial.GOLEMANCY_COPPER.packed();
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final Id IRON_BLOCK = Id.minecraft("iron_block");
    private static final double STRIDE_DUST_BACK = 0.5D;
    private static final double CRACK_RADIUS = 1.5D;
    private static final int RING_IN = 3;
    private static final int RING_OUT = 6;

    private TamingGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("steed_trample", 10, TamingGolemancyCues::steedTrample);
        cues.cue("iron_ward", 14, TamingGolemancyCues::ironWard);
    }

    /** A footfall kicks dust behind the golem; a trampled creature takes a flash and the block chips under the golem. */
    static void steedTrample(CueKit k) {
        Vec3 heading = TamingPairCues.level(k.vector("direction", k.heading()));
        if ("hit".equals(k.args().text("kind", "stride"))) {
            hit(k, heading);
            return;
        }
        Vec3 foot = k.ground();
        MotionArt.gust(k, 0, foot.subtract(heading.multiply(STRIDE_DUST_BACK)), 0.1D, 0.7D, 0, 6, IRON);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.9D, 0.9D);
        }
    }

    private static void hit(CueKit k, Vec3 heading) {
        Vec3 chest = k.anchor().add(0.0D, 0.8D, 0.0D);
        MotionArt.impact(k, 0, chest, 0.7D, 0, 7, IRON);
        TradeArt.chipsOut(k, 4, chest, heading.add(0.0D, 0.6D, 0.0D), k.args().id("block", IRON_BLOCK),
                TradeArt.Chips.thrown(6, 0.2D).size(0.06D, 0.1D), k.age(), 10);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), chest, heading, 35.0D, 5, 0.1D, 0.3D);
            k.sound("minecraft:entity.iron_golem.attack", 0.8D, 1.0D);
        }
    }

    /** The slam cracks the ground under the golem and rings its rune; a mend lifts hearts over the pet. */
    static void ironWard(CueKit k) {
        if ("mend".equals(k.args().text("kind", "slam"))) {
            mend(k);
            return;
        }
        double tall = k.number("tall", 2.7D);
        Vec3 foot = k.ground();
        MotionArt.crack(k, 0, foot, CRACK_RADIUS, 0, 12, IRON);
        MotionArt.impact(k, 1, foot.add(0.0D, tall * 0.55D, 0.0D), 0.9D, 1, 6, COPPER);
        TradeArt.chipsOut(k, 8, foot, null, IRON_BLOCK, TradeArt.Chips.settle(6, 0.1D, 0.12D, foot.y()).size(0.06D, 0.1D),
                k.age(), 10);
        double ring = GearMeshes.life(k, RING_IN, RING_OUT);
        if (ring > 0.0D) {
            double reach = 0.5D + 0.9D * Shells.ease((k.age() + 1.0D) / 8.0D);
            k.mesh(2, WorldMeshes.disc(BlockingCues.EDGE_RING, foot.add(0.0D, 0.05D, 0.0D), reach * 0.8D, reach).axis(Vec3.UP)
                    .segments(32).tint(RUNE).alpha(0.7D * ring));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.7D, 1.0D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.iron_golem.hurt", 0.6D, 0.8D);
        }
    }

    private static void mend(CueKit k) {
        double tall = k.number("tall", 0.8D);
        Vec3 foot = k.ground();
        double fade = GearMeshes.life(k, RING_IN, RING_OUT);
        if (fade > 0.0D) {
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, foot.add(0.0D, 0.04D, 0.0D), 0.25D, 0.5D).axis(Vec3.UP)
                    .segments(24).tint(HIDE).alpha(0.45D * fade));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:heart"), foot.add(0.0D, tall + 0.2D, 0.0D), 2, 0.2D, 0.02D);
        }
    }
}
