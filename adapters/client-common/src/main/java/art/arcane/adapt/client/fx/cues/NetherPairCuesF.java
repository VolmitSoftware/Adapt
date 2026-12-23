package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Nether leading Chronos: Quickened Flame's burst on a burning target and Borrowed Heat's line to the payer. */
final class NetherPairCuesF {
    static final int BURST_TICKS = 12;
    static final int DEBT_TICKS = 10;
    private static final int RUSH_TICKS = 5;
    private static final double MAX_DAMAGE = 24.0D;
    private static final double CHEST = 1.1D;

    private NetherPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.cue("quickened_flame", BURST_TICKS, NetherPairCuesF::quickenedFlame);
        cues.cue("borrowed_heat", DEBT_TICKS, NetherPairCuesF::borrowedHeat);
    }

    /**
     * Quickened Flame. The target's flames rush up its body in a ring of soul fire, a brass clock ring ticks out from
     * its chest, and the fire ends in a single burst of embers sized by the damage dealt.
     */
    static void quickenedFlame(CueKit k) {
        double damage = Math.max(1.0D, Math.min(MAX_DAMAGE, k.number("damage", 8.0D)));
        double rush = Shells.ease((k.age() + 1.0D) / RUSH_TICKS);
        double fade = k.envelope(1, 6);
        Vec3 feet = k.anchor();
        ElementLooks.flames(k, 0, feet, k.number("radius", 0.4D), 0.4D + 1.2D * rush, fade, true);
        Looks.wave(k, 1, feet.add(0.0D, CHEST, 0.0D), 0.3D, 1.6D, 0, 6, 6, SkillMaterial.CHRONOS_BRASS.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.6D, 1.6D);
            k.sound("minecraft:entity.blaze.shoot", 0.4D, 1.4D);
        }
        if (k.at(RUSH_TICKS)) {
            Vec3 chest = feet.add(0.0D, CHEST, 0.0D);
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), chest, k.count(4 + (int) (damage / 3.0D)), 0.35D, 0.12D);
            k.cone(k.brush("adapt:brimstone", "minecraft:lava"), chest, new Vec3(0.0D, 1.0D, 0.0D), 35.0D, k.count(4),
                    0.1D, 0.3D);
        }
    }

    /**
     * Borrowed Heat. A thin line of ash and clock ticks runs from the owner to the mob that pays the pulse and dies out
     * at the payer, with a small soul flame where it lands.
     */
    static void borrowedHeat(CueKit k) {
        Vec3 to = k.entity("target");
        if (to == null) {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ash_fall", "minecraft:ash"), k.anchor(), k.count(3), 0.2D, 0.02D);
                k.sound("minecraft:block.note_block.hat", 0.4D, 1.2D);
            }
            return;
        }
        Vec3 chest = to.add(0.0D, CHEST, 0.0D);
        double run = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = k.envelope(1, 6);
        Vec3 head = k.anchor().add(chest.subtract(k.anchor()).multiply(run));
        Looks.tether(k, 0, k.anchor(), head, 0.04D, fade, SkillMaterial.NETHER_CRUST.packed());
        if (k.every(2)) {
            k.point(k.brush("adapt:ash_fall", "minecraft:ash"), head, new Vec3(0.0D, 0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.4D, 1.2D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.blaze.hurt", 0.3D, 1.6D);
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), chest, k.count(3), 0.2D, 0.03D);
        }
    }
}
