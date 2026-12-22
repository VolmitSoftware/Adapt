package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's Golemancy pair cues: the iron golem the raised shield calls, and the dust it crumbles into. */
final class BlockingGolemancyCues {
    private static final Id IRON_BLOCK = Id.minecraft("iron_block");
    private static final int PLATES = 4;
    private static final int CLANK_GAP = 2;
    private static final int FLASH_TICK = 9;

    private BlockingGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bulwark_golem", 16, BlockingGolemancyCues::bulwarkGolem);
        cues.cue("bulwark_fade", 14, BlockingGolemancyCues::bulwarkFade);
    }

    /**
     * Bulwark Golem, anchored on the golem's feet the tick it stands: four iron plates rise out of the ground one after
     * another, each with a low anvil clank, then the rune flares over the chest as the plates give way to the golem and
     * the repair sound rings. {@code tall} is the golem's height.
     */
    static void bulwarkGolem(CueKit k) {
        double tall = k.number("tall", 2.7D);
        Vec3 foot = k.ground();
        double plate = tall / PLATES;
        for (int i = 0; i < PLATES; i++) {
            int start = i * CLANK_GAP;
            if (k.at(start)) {
                k.sound("minecraft:block.anvil.place", 0.5D, 0.5D + 0.05D * i);
            }
            double rise = GearMeshes.window(k, start, CLANK_GAP + 1);
            double fade = k.age() <= FLASH_TICK ? 1.0D : Math.max(0.0D, (FLASH_TICK + 5 - k.age()) / 5.0D);
            if ((rise >= 0.0D || k.age() > start) && fade > 0.0D) {
                double share = rise >= 0.0D ? Shells.ease(rise) : 1.0D;
                double width = i == 1 ? 1.5D : 1.0D;
                Vec3 center = foot.add(0.0D, (plate * i) + (plate * 0.5D * share), 0.0D);
                k.mesh(i, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(width, plate * share, 1.0D), Quat.IDENTITY))
                        .tint(SkillMaterial.GOLEMANCY_IRON.packed()).alpha(0.9D * fade));
            }
        }
        TradeArt.chipsOut(k, 8, foot, null, IRON_BLOCK, TradeArt.Chips.settle(5, 0.08D, 0.1D, foot.y()).size(0.06D, 0.09D), k.age(), 10);
        double flash = GearMeshes.window(k, FLASH_TICK, 5);
        if (flash >= 0.0D) {
            double radius = 0.3D + 0.7D * Shells.ease(flash);
            k.mesh(PLATES, WorldMeshes.disc(BlockingCues.EDGE_RING, foot.add(0.0D, tall * 0.6D, 0.0D), radius * 0.8D, radius).axis(Vec3.UP)
                    .segments(32).tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(0.8D * (1.0D - flash)));
        }
        if (k.at(FLASH_TICK)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 1.0D);
        }
    }

    /**
     * Bulwark Golem fading, anchored on the golem's feet when its time ends: a ghost of its body shrinks into the ground
     * while iron dust and chips fall from where it stood, with a soft death sound.
     */
    static void bulwarkFade(CueKit k) {
        double tall = k.number("tall", 2.7D);
        Vec3 foot = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.death", 0.4D, 1.4D);
        }
        double life = GearMeshes.window(k, 0, 9);
        if (life >= 0.0D) {
            double left = 1.0D - Shells.ease(life);
            double height = Math.max(0.05D, tall * left);
            k.mesh(0, WorldMeshes.box(foot.add(0.0D, height * 0.5D, 0.0D),
                    new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(1.2D, height, 1.0D), Quat.IDENTITY))
                    .tint(SkillMaterial.GOLEMANCY_IRON.packed()).alpha(0.6D * left));
        }
        TradeArt.chipsOut(k, 4, foot.add(0.0D, tall * 0.5D, 0.0D), null, IRON_BLOCK,
                TradeArt.Chips.settle(8, 0.04D, 0.02D, foot.y()).size(0.05D, 0.08D), k.age(), 12);
    }
}
