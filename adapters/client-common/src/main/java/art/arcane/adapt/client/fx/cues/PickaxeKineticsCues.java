package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Kinetics abilities. Rockhammer: stone dust and a thin ring gather on the mace as the momentum
 * builds, and the release heaves a mound of the last mined block round the struck creature. Titan Bore: the bore face
 * cracks and a fan of chips sprays back toward the miner, wider for a Titan and tight for a Pocket.
 */
final class PickaxeKineticsCues {
    static final int ROCKHAMMER_TICKS = 16;
    static final int TITAN_BORE_TICKS = 12;
    private static final Id STONE = Id.minecraft("stone");
    private static final int CHARGE_TICKS = 12;
    private static final int RING_IN = 3;
    private static final int RING_OUT = 5;
    private static final int HEAVE_TICKS = 12;
    private static final double RING_SPAN = 0.15D;
    private static final double FAN_BASE_DEGREES = 25.0D;
    private static final double FAN_PER_BLOCK_DEGREES = 6.0D;

    private PickaxeKineticsCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rockhammer", ROCKHAMMER_TICKS, PickaxeKineticsCues::rockhammer);
        cues.cue("titan_bore", TITAN_BORE_TICKS, PickaxeKineticsCues::titanBore);
    }

    /** Phase 0 gathers dust and a ring on the mace; phase 1 heaves the mined block's mound round the struck creature. */
    static void rockhammer(CueKit k) {
        Vec3 anchor = k.anchor();
        Id block = k.id("block", STONE);
        if (k.integer("phase", 1) == 0) {
            if (k.age() < CHARGE_TICKS) {
                double share = Math.min(1.0D, (k.age() + 1.0D) / CHARGE_TICKS);
                double ring = 0.25D + 0.2D * share;
                k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, anchor, ring - RING_SPAN, ring).segments(24)
                        .tint(SkillMaterial.PICKAXE_STONE.packed()).alpha(0.4D * k.envelope(RING_IN, RING_OUT)));
            }
            if (k.at(0)) {
                k.scatter(k.block(block), anchor, 6, 0.3D, 0.02D);
                k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.4D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 1.0D));
        if (k.age() <= HEAVE_TICKS) {
            double share = Shells.ease((k.age() + 1.0D) / (HEAVE_TICKS + 1.0D));
            TradeArt.heave(k, 0, anchor, 0.4D + share * radius, 0.45D, 0.18D * Math.sin(share * Math.PI),
                    Shells.ease((HEAVE_TICKS + 1.0D - k.age()) / 4.0D), block);
        }
        TradeArt.chipsOut(k, 1, anchor, null, block, TradeArt.Chips.settle(8, 0.08D, 0.14D, anchor.y() - 0.05D),
                k.age(), ROCKHAMMER_TICKS);
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.PICKAXE_STONE, 0.9F), anchor, radius, 12, 0.1D, 0.05D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 0.9D, 1.0D);
        }
    }

    /** The bore face cracks to the size of the bore and a fan of its rock sprays back toward the miner. */
    static void titanBore(CueKit k) {
        Vec3 into = RiftArt.unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 face = k.anchor().subtract(into.multiply(0.5D));
        Vec3 back = into.multiply(-1.0D);
        boolean titan = k.flag("titan");
        int width = Math.max(1, k.integer("width", 1));
        int height = Math.max(1, k.integer("height", 1));
        Id block = k.id("block", STONE);
        double reach = Math.max(width, height) * 0.5D;
        if (k.age() <= 8) {
            TradeArt.fracture(k, 0, face, back, 0.2D + reach * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 3.0D)),
                    Shells.ease((9.0D - k.age()) / 5.0D));
        }
        if (k.at(0)) {
            k.cone(k.block(block), face, back, FAN_BASE_DEGREES + FAN_PER_BLOCK_DEGREES * Math.max(width, height),
                    4 + 3 * width, 0.08D, 0.26D);
            k.cone(k.dust(SkillMaterial.PICKAXE_STONE, 0.8F), face, back, FAN_BASE_DEGREES + FAN_PER_BLOCK_DEGREES * width,
                    2 + width, 0.05D, 0.16D);
            k.sound("minecraft:block.stone.break", 0.7D, titan ? 0.6D : 1.5D);
        }
    }
}
