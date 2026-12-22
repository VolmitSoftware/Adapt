package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the Swords and Pickaxe pair: the steel cut and stone chips of Pickblade, the grey flecks that settle on
 * the arms for Deep Kill and the cracked blow of Shatter. Steel is the sword's and acts; stone is the pickaxe's and
 * answers.
 */
final class SwordsPickaxeCues {
    private static final int STEEL = SkillMaterial.SWORDS_STEEL.packed();
    private static final int STONE = SkillMaterial.PICKAXE_STONE.packed();
    private static final Id ROCK = Id.minecraft("stone");
    private static final Id DEEPSLATE = Id.minecraft("deepslate");
    private static final int MAX_TIER = 4;

    private SwordsPickaxeCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pickblade", 8, SwordsPickaxeCues::pickblade);
        cues.cue("deep_kill", 10, SwordsPickaxeCues::deepKill);
        cues.cue("shatter", 12, SwordsPickaxeCues::shatter);
    }

    /**
     * Pickblade: a steel cut crosses the body along the swing, steel sparks fly out with a few stone chips, and the
     * sword's swing sounds low under a stone knock.
     */
    static void pickblade(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 facing = k.heading();
        Vec3 across = CueKit.side(facing).multiply(0.35D);
        GearMeshes.streak(k, 0, GearMeshes.SLASH, STEEL, at.add(across).add(0.0D, 0.25D, 0.0D),
                at.subtract(across).add(0.0D, -0.25D, 0.0D), 0.08D, 0, 6);
        if (k.at(0)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), at, facing, 30.0D, 8, 0.2D, 0.45D);
            k.scatter(k.block(ROCK), at, 6, 0.3D, 0.1D);
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.7D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.stone.hit", 0.5D, 1.1D);
        }
    }

    /**
     * Deep Kill: grey stone flecks settle round the arms, more of them for each tier you hold, with a soft stone knock
     * per stack; a kill adds a low deepslate thud and a ring of dust on the ground.
     */
    static void deepKill(CueKit k) {
        Vec3 at = k.anchor();
        int tier = Math.max(1, Math.min(MAX_TIER, k.integer("tier", 1)));
        int stacks = Math.max(1, k.integer("stacks", 1));
        boolean kill = k.flag("kill");
        if (k.during(0, 6)) {
            int flecks = 1 + tier;
            for (int index = 0; index < flecks; index++) {
                double angle = index * Math.PI * 2.0D / flecks + 0.5D * k.age();
                double height = 0.15D - 0.05D * k.age();
                k.point(k.brush("adapt:rock_chip", "minecraft:white_ash"),
                        at.add(Math.cos(angle) * 0.4D, height, Math.sin(angle) * 0.4D), new Vec3(0.0D, -0.02D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.hit", 0.3D, 0.8D + 0.1D * tier);
            k.scatter(k.block(DEEPSLATE), at, stacks * 2, 0.35D, 0.04D);
        }
        if (kill) {
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, STONE, at.add(0.0D, -0.95D, 0.0D), 0.2D, 1.1D, 0, 8);
            if (k.at(1)) {
                k.sound("minecraft:block.deepslate.place", 0.5D, 0.8D);
            }
        }
    }

    /**
     * Shatter: two steel cuts cross on the body and stone chips burst out of them with a high, quiet anvil ring; a
     * stunned creature gets a stone ring on the ground, and a broken wall sends more chips along the blow.
     */
    static void shatter(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 facing = k.heading();
        Vec3 across = CueKit.side(facing).multiply(0.3D);
        GearMeshes.streak(k, 0, GearMeshes.SLASH, STEEL, at.add(across).add(0.0D, 0.3D, 0.0D),
                at.subtract(across).add(0.0D, -0.3D, 0.0D), 0.07D, 0, 6);
        GearMeshes.streak(k, 1, GearMeshes.SLASH, STEEL, at.subtract(across).add(0.0D, 0.3D, 0.0D),
                at.add(across).add(0.0D, -0.3D, 0.0D), 0.07D, 1, 6);
        if (k.flag("stun")) {
            GearMeshes.shock(k, 2, GearMeshes.SHOCK, STONE, at.add(0.0D, -0.85D, 0.0D), 0.2D, 1.0D, 0, 9);
        }
        int wall = k.integer("wall", 0);
        if (k.at(0)) {
            k.scatter(k.block(ROCK), at, 8, 0.35D, 0.12D);
            k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), at, facing, 35.0D, 6 + 4 * wall, 0.2D, 0.5D);
            k.sound("minecraft:block.anvil.land", 0.25D, 1.8D);
        }
    }
}
