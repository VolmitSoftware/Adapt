package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking's Nether pair cues. Ember Guard: a soul-flame crown round a branded attacker with slate chips off the
 * shield, and a blue soul-flame streak behind a returned shot. Infernal Bash: a ring and crown of hellfire round the
 * bashed target and an orange glow on the striker's shield rim. Withering Parry: a crooked black shoot rots up
 * through the parried attacker and wilts.
 */
final class BlockingNetherCues {
    static final int EMBER_CATCH_TICKS = 14;
    static final int INFERNAL_BASH_TICKS = 14;
    static final int WITHER_PARRY_TICKS = 16;
    private static final String SOUL_FLAME = "minecraft:soul_fire_flame";
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final double RETURN_LENGTH = 7.0D;
    private static final int RING_TICKS = 10;

    private BlockingNetherCues() {
    }

    static void register(CueSet cues) {
        cues.cue("ember_catch", EMBER_CATCH_TICKS, BlockingNetherCues::emberCatch);
        cues.cue("infernal_bash", INFERNAL_BASH_TICKS, BlockingNetherCues::infernalBash);
        cues.cue("wither_parry", WITHER_PARRY_TICKS, BlockingNetherCues::witherParry);
    }

    /**
     * Ember Guard. Phase 0, on a branded attacker or a creature a returned shot struck: a soul-flame crown rises round
     * its feet and slate chips fly from the shield side, facing {@code direction}. Phase 1, on the defender: a soul
     * streak runs 7 blocks along {@code direction}, the way the returned shot flies.
     */
    static void emberCatch(CueKit k) {
        Vec3 dir = unit(k.vector("direction", null), k.look());
        if (k.integer("phase", 0) == 1) {
            Vec3 from = k.anchor().add(dir.multiply(0.6D));
            GearMeshes.streak(k, 0, GearMeshes.SOUL_FLAME, SkillMaterial.NETHER_SOUL.packed(), from,
                    from.add(dir.multiply(RETURN_LENGTH)), 0.4D, 0, 12);
            if (k.at(0)) {
                k.cone(k.brush("soul_flame", SOUL_FLAME), from, dir, 20.0D, 8, 0.05D, 0.2D);
                k.sound("minecraft:item.firecharge.use", 0.6D, 1.4D);
            }
            return;
        }
        Vec3 ground = k.ground().add(0.0D, 0.03D, 0.0D);
        GearMeshes.crown(k, 0, GearMeshes.SOUL_FLAME, SkillMaterial.NETHER_SOUL.packed(), ground, 0.15D, 0.5D, 0.9D, 0, 12);
        if (k.at(0)) {
            Vec3 shield = k.anchor().subtract(CueKit.flat(dir).multiply(0.5D));
            k.scatter(k.dust(SkillMaterial.BLOCKING_SLATE, 0.7F), shield, 3, 0.15D, 0.02D);
            k.scatter(k.brush("soul_flame", SOUL_FLAME), k.anchor(), 8, 0.3D, 0.03D);
            k.sound("minecraft:block.soul_sand.break", 0.5D, 1.2D);
        }
    }

    /**
     * Infernal Bash. Phase 0, on the bashed target: a ring of {@code radius} rolls out over the ground and a flame crown
     * rises behind it, with flame and lava drip thrown from the ring. Phase 1, on the striker: the shield rim glows
     * orange for a moment, facing {@code direction}.
     */
    static void infernalBash(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            Vec3 facing = BlockingCues.unitLevel(k.vector("direction", null), BlockingCues.unitLevel(k.look(), NORTH));
            Vec3 face = BlockingCues.guardPoint(k, facing);
            double glow = 0.8D * k.envelope(3, 6);
            if (glow > 0.0D) {
                k.mesh(0, BlockingCues.seam(face.add(facing.multiply(0.05D)), facing, 1.0D, 1.0D)
                        .tint(SkillMaterial.NETHER_EMBER.packed()).alpha(glow));
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 ground = k.ground().add(0.0D, 0.03D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.FLAME, SkillMaterial.NETHER_EMBER.packed(), ground, 0.5D, radius, 0, RING_TICKS);
        GearMeshes.crown(k, 1, GearMeshes.FLAME, SkillMaterial.NETHER_EMBER.packed(), ground, 0.3D, radius * 0.85D, 1.0D, 1, 12);
        if (k.at(0)) {
            k.ring(k.brush("flame", "minecraft:flame"), ground.add(0.0D, 0.1D, 0.0D), radius * 0.7D, 20, 0.08D, 0.04D);
            k.ring(k.brush("dripping_lava", "minecraft:dripping_lava"), ground.add(0.0D, 0.8D, 0.0D), radius * 0.5D, 10, 0.02D, 0.0D);
            k.sound("minecraft:entity.blaze.shoot", 0.7D, 0.9D);
            k.sound("minecraft:item.firecharge.use", 0.7D, 1.0D);
        }
    }

    /**
     * Withering Parry. On the parried attacker: a crooked black shoot rises through its chest, forks and wilts, with
     * soul flakes off its shoulders and a faint wither skeleton hurt. {@code height} sizes the shoot.
     */
    static void witherParry(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.wither_skeleton.hurt", 0.25D, 0.8D);
            k.scatter(k.brush("soul", "minecraft:soul"), k.anchor(), 4, 0.25D, 0.03D);
        }
        Vec3 forward = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 side = CueKit.side(forward);
        double height = Math.clamp(k.number("height", 1.8D), 0.45D, 2.5D);
        Vec3 stem = new Vec3(0.0D, height * 0.38D, 0.0D).subtract(forward.multiply(0.39D));
        double rise = Math.min(1.0D, (k.age() + 1) / 7.0D);
        double wilt = Math.max(0.0D, (k.age() - 7) / 8.0D);
        Vec3 fork = stem.add(0.0D, 0.23D * height * rise, 0.0D).add(side.multiply(-0.16D));
        MeshArt.taper(k, 0, 0x241B2B, 0.102D, 1.0D - wilt,
                stem.add(side.multiply(0.36D)), stem.add(0.0D, -0.08D, 0.0D), fork,
                fork.add(side.multiply(0.17D)).add(0.0D, 0.13D * height * rise, 0.0D),
                fork.add(side.multiply(0.44D)).add(0.0D, 0.23D * height * rise - 0.25D * wilt, 0.0D),
                fork.add(side.multiply(0.57D)).add(0.0D, 0.14D * height * rise - 0.48D * wilt, 0.0D));
        if (k.age() >= 3) {
            MeshArt.taper(k, 1, 0x513855, 0.064D, 1.0D - wilt * 1.5D,
                    fork, fork.add(side.multiply(-0.21D)).add(0.0D, 0.04D, 0.0D),
                    fork.add(side.multiply(-0.33D)).add(0.0D, 0.18D * rise, 0.0D),
                    fork.add(side.multiply(-0.27D)).add(0.0D, 0.37D * rise - wilt * 0.46D, 0.0D));
        }
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        Vec3 chosen = vector == null || vector.lengthSquared() < 1.0E-6D ? fallback : vector;
        return chosen == null || chosen.lengthSquared() < 1.0E-6D ? NORTH : chosen.normalize();
    }
}
