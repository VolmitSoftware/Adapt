package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Pickaxe: Bore Dash's breach, Ice Axe's pull and Tunnel Runner's chips. */
final class AgilityPairCuesPickaxe {
    static final int BORE_TICKS = 10;
    static final int PULL_TICKS = 8;
    static final int CHIPS_TICKS = 6;
    private static final Id STONE = Id.minecraft("stone");
    private static final float LINE_SIZE = 0.8F;

    private AgilityPairCuesPickaxe() {
    }

    static void register(CueSet cues) {
        cues.cue("bore_dash", BORE_TICKS, AgilityPairCuesPickaxe::boreDash);
        cues.cue("ice_axe", PULL_TICKS, AgilityPairCuesPickaxe::iceAxe);
        cues.cue("tunnel_runner", CHIPS_TICKS, AgilityPairCuesPickaxe::tunnelRunner);
    }

    /**
     * The tunnel mouth cracks open in the rock's own texture, a burst of its chips flies out ahead, and the dash lines
     * run stone gray down the bore.
     */
    static void boreDash(CueKit k) {
        Id block = k.id("block", STONE);
        Vec3 heading = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 mouth = k.anchor();
        MotionArt.crack(k, 0, mouth, heading.multiply(-1.0D), 1.3D, 0, BORE_TICKS, SkillMaterial.PICKAXE_STONE.packed());
        if (k.at(0)) {
            k.cone(k.block(block), mouth, heading, 55.0D, k.count(18), 0.12D, 0.4D);
            k.sound("minecraft:block.stone.break", 0.9D, 0.8D);
        }
        if (k.age() < 5) {
            CueMotifs.speedLines(k, k.dust(SkillMaterial.PICKAXE_STONE, LINE_SIZE), mouth, heading.multiply(-1.0D), 3, 0.35D);
        }
    }

    /** A pick scrape: chips leave the contact along the wall, with a spark or two on deepslate. */
    static void iceAxe(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Vec3 normal = AgilityArt.flatUnit(new Vec3(k.number("nx", 0.0D), 0.0D, k.number("nz", 0.0D)), k.heading().multiply(-1.0D));
        Vec3 contact = new Vec3(k.number("fx", k.anchor().x()), k.number("fy", k.anchor().y()), k.number("fz", k.anchor().z()));
        Id block = k.id("block", STONE);
        for (int i = 0; i < 4; i++) {
            Vec3 out = CueKit.turn(normal, (k.random().nextDouble() - 0.5D) * 60.0D)
                    .add(0.0D, (k.random().nextDouble() - 0.3D) * 0.5D, 0.0D);
            AgilityArt.faceChip(k, block, contact.add(normal.multiply(0.02D)), out, 0.04D, PULL_TICKS);
        }
        if (block.path().contains("deepslate")) {
            k.scatter(k.brush("electric_spark"), contact.add(normal.multiply(0.05D)), k.count(3), 0.1D, 0.08D);
        }
        k.sound("minecraft:item.axe.scrape", 0.4D, 1.3D);
    }

    /** Chips fly harder the faster the run: the count and speed follow the run bonus the dig carries. */
    static void tunnelRunner(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Id block = k.id("block", STONE);
        double share = Math.max(0.0D, Math.min(1.0D, k.number("share", 0.0D)));
        Vec3 at = k.anchor();
        k.cone(k.block(block), at, k.heading().multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 50.0D, k.count(6 + (int) Math.round(10.0D * share)),
                0.1D + 0.15D * share, 0.3D + 0.3D * share);
        if (share > 0.0D) {
            CueMotifs.speedLines(k, k.dust(SkillMaterial.AGILITY_AIR, LINE_SIZE), k.at(0.0D, 0.0D, 0.0D), k.heading(),
                    1 + (int) Math.round(3.0D * share), 0.25D);
        }
        k.sound("minecraft:block.deepslate.break", 0.5D, 1.1D + 0.3D * share);
    }
}
