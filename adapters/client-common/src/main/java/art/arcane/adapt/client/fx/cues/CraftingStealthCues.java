package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Crafting leading Stealth: warm iron at the bench, grey wool and dark smoke on the result. */
final class CraftingStealthCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id ZOMBIE_HEAD = Id.minecraft("zombie_head");
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();

    private CraftingStealthCues() {
    }

    static void register(CueSet cues) {
        cues.cue("felt_lining", 12, CraftingStealthCues::feltLining);
        cues.cue("smoke_hem", 14, CraftingStealthCues::smokeHem);
        cues.cue("skull_mask", 12, CraftingStealthCues::skullMask);
    }

    /**
     * Felt Lining: lining a piece closes a warm-iron ring and a grey wool ring over the bench with a puff of fibres;
     * while you move unseen a faint grey ring lies at the boots for a moment, a wisp rising from it.
     */
    static void feltLining(CueKit k) {
        Rgb wool = k.color("wool", SkillMaterial.STEALTH_WOOL);
        boolean lining = "line".equals(k.args().text("kind", "walk"));
        Vec3 at = k.anchor();
        double alpha = k.envelope(2, 8) * k.firstPersonFade(at);
        if (lining) {
            double close = Shells.ease((k.age() + 1.0D) / 4.0D);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.9D, 0.0D), 0.5D - 0.2D * close, 0.58D - 0.2D * close)
                    .axis(Vec3.UP).segments(32).tint(WARM_IRON).alpha(alpha));
            k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.93D, 0.0D), 0.4D - 0.18D * close, 0.46D - 0.18D * close)
                    .axis(Vec3.UP).segments(28).tint(wool.packed()).alpha(alpha));
            if (k.at(0)) {
                k.scatter(k.dust(wool, 0.9F), at.add(0.0D, 0.9D, 0.0D), 8, 0.25D, 0.01D);
                k.sound("minecraft:block.wool.place", 0.6D, 1.1D);
            }
            return;
        }
        double grow = Shells.ease((k.age() + 1.0D) / 6.0D);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.03D, 0.0D), 0.1D + 0.12D * grow, 0.2D + 0.14D * grow)
                .axis(Vec3.UP).segments(20).tint(wool.packed()).alpha(alpha * 0.6D));
        if (k.at(0)) {
            k.scatter(k.dust(wool, 0.6F), at.add(0.0D, 0.15D, 0.0D), 2, 0.08D, 0.015D);
            k.sound("minecraft:block.wool.step", 0.12D, 0.7D);
        }
    }

    /**
     * Smoke Hem: a ring of dark smoke opens from the feet and widens outward on the side the mob stood, a hiss and a
     * soft deflect under it, and a puff of smoke rises where the pellet burst.
     */
    static void smokeHem(CueKit k) {
        Vec3 toward = GearMeshes.unit(k.vector("toward", k.heading()), k.heading());
        Vec3 at = k.anchor();
        double open = Shells.ease((k.age() + 1.0D) / 6.0D);
        double alpha = k.envelope(1, 8) * k.firstPersonFade(at);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.03D, 0.0D), 0.2D + 0.9D * open, 0.4D + 1.1D * open)
                .axis(Vec3.UP).segments(36).tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(alpha));
        k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.05D, 0.0D), 0.1D + 0.5D * open, 0.25D + 0.6D * open)
                .axis(Vec3.UP).segments(28).tint(WARM_IRON).alpha(alpha * 0.5D));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.STEALTH_SMOKE, 1.1F), at.add(0.0D, 0.3D, 0.0D), 10, 0.4D, 0.02D);
            k.cone(k.dust(SkillMaterial.STEALTH_SMOKE, 0.9F), at.add(0.0D, 0.2D, 0.0D), toward, 50.0D, 6, 0.04D, 0.12D);
            k.sound("minecraft:entity.breeze.deflect", 0.3D, 1.2D);
        }
    }

    /**
     * Skull Mask: donning or crafting the mask draws a small warm-iron ring round the head with the head's own chips
     * falling off it and the family's ambient murmur at a low pitch.
     */
    static void skullMask(CueKit k) {
        Id head = k.id("head", ZOMBIE_HEAD);
        boolean crafted = "craft".equals(k.args().text("kind", "equip"));
        Vec3 at = k.anchor();
        double alpha = k.envelope(2, 8) * k.firstPersonFade(at);
        double open = Shells.ease((k.age() + 1.0D) / 5.0D);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.15D + 0.15D * open, 0.22D + 0.15D * open).axis(Vec3.UP).segments(28)
                .tint(crafted ? WARM_IRON : SkillMaterial.STEALTH_WOOL.packed()).alpha(alpha));
        if (k.at(0)) {
            k.scatter(k.item(head), at, crafted ? 5 : 3, 0.15D, 0.03D);
            k.sound("minecraft:" + voice(head), 0.35D, 0.6D);
        }
    }

    private static String voice(Id head) {
        return switch (head.path()) {
            case "skeleton_skull" -> "entity.skeleton.ambient";
            case "creeper_head" -> "entity.creeper.hurt";
            case "wither_skeleton_skull" -> "entity.wither_skeleton.ambient";
            case "piglin_head" -> "entity.piglin.ambient";
            case "dragon_head" -> "entity.enderman.ambient";
            default -> "entity.zombie.ambient";
        };
    }
}
