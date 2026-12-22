package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Golemancy: Iron Echo Slam, Ironbark Bond and Carpenter's Mend. The axe
 * draws the action in bark and steel; Golemancy's iron plates carry the result.
 */
final class AxesGolemancyPairCues {
    private static final int IRON = SkillMaterial.GOLEMANCY_IRON.packed();
    private static final Id OAK_LOG = TradeArt.blockTexture(Id.minecraft("oak_log"));
    private static final int MAX_BANDS = 3;
    private static final int MAX_CHIPS = 8;

    private AxesGolemancyPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("golem_slam", 10, AxesGolemancyPairCues::golemSlam);
        cues.cue("bark_bond", 14, AxesGolemancyPairCues::barkBond);
        cues.cue("carpenters_mend", 12, AxesGolemancyPairCues::carpentersMend);
    }

    /**
     * Iron Echo Slam. Where a golem lands, a ring of iron-grey force skims out to {@code radius} under a low crown of
     * dust, and iron flakes fly up from the point of impact, under the iron golem's attack and a short anvil land.
     */
    static void golemSlam(CueKit k) {
        double radius = Math.max(1.5D, k.number("radius", 3.0D));
        Vec3 ground = k.anchor();
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, IRON, ground, 0.3D, radius, 0, 9);
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, AxesArt.STEEL, ground.add(0.0D, 0.02D, 0.0D), 0.2D, radius * 0.7D, 1, 8);
        GearMeshes.crown(k, 2, GearMeshes.SPLASH, 0x8A8A80, ground, 0.4D, radius * 0.8D, 0.5D, 0, 9);
        if (k.at(0)) {
            k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), ground, Vec3.UP, 55.0D, MAX_CHIPS, 0.1D, 0.25D);
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 0.8D);
            k.sound("minecraft:block.anvil.land", 0.3D, 1.5D);
        }
    }

    /**
     * Ironbark Bond. Three bands of bark close round the golem from the feet up, each fading in over 3 ticks and out over
     * 5, under a soft wood creak. With flag {@code heal} the bands rise slower and sawdust lifts off the plates.
     */
    static void barkBond(CueKit k) {
        boolean heal = k.flag("heal");
        Vec3 feet = k.anchor();
        double fade = k.envelope(3, 5);
        for (int band = 0; band < MAX_BANDS; band++) {
            double share = GearMeshes.window(k, band * (heal ? 3 : 2), 8);
            if (share < 0.0D) {
                continue;
            }
            double y = 0.5D + 0.7D * band;
            double close = Shells.ease(Math.min(1.0D, share * 1.6D));
            double radius = 1.1D - 0.25D * close;
            k.mesh(band, WorldMeshes.band(OAK_LOG, feet, radius, y, y + 0.3D).segments(16).tint(AxesArt.BARK).alpha(0.85D * fade));
        }
        if (heal && k.every(3)) {
            k.scatter(k.brush("adapt:sawdust", "minecraft:composter"), feet.add(0.0D, 1.4D, 0.0D), 2, 0.5D, 0.02D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.4D, 0.7D);
        }
    }

    /**
     * Carpenter's Mend. At the golem's plates wood shavings and sparks fly up in a cone while a band of iron flashes
     * round the chest, under one hammer knock on an anvil.
     */
    static void carpentersMend(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 1.3D, 0.0D);
        double share = GearMeshes.window(k, 0, 6);
        if (share >= 0.0D) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, chest, 0.7D + 0.2D * share, -0.2D, 0.2D).segments(16).tint(IRON)
                    .alpha(GearMeshes.flare(share) * 0.7D));
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:woodchip", "minecraft:crit"), chest, Vec3.UP, 60.0D, MAX_CHIPS, 0.08D, 0.2D);
            k.cone(k.brush("minecraft:crit"), chest, Vec3.UP, 70.0D, 4, 0.1D, 0.25D);
            k.sound("minecraft:block.anvil.hit", 0.5D, 1.5D);
        }
    }
}
