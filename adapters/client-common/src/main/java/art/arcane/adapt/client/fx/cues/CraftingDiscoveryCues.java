package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Crafting leading Discovery: warm and cold iron worked by the hand, brass and cyan where study shows. */
final class CraftingDiscoveryCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id LINE = Shells.texture("line");
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    private static final int COLD_IRON = SkillMaterial.CRAFTING_COLD_IRON.packed();
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();

    private CraftingDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("studied_plate", 8, CraftingDiscoveryCues::studiedPlate);
        cues.cue("seam_finder", 12, CraftingDiscoveryCues::seamFinder);
        cues.cue("relic_settings", 12, CraftingDiscoveryCues::relicSettings);
    }

    /**
     * Studied Plate: where a studied species' blow lands on a crafted piece, a cold-iron plate ring turns toward the
     * attacker with a brass ring inside it, and a few grey ink motes lift off it behind a page rustle.
     */
    static void studiedPlate(CueKit k) {
        Vec3 facing = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Vec3 at = k.anchor();
        double cut = Math.max(0.0D, Math.min(1.0D, k.number("cut", 2.0D) / 8.0D));
        double alpha = k.envelope(1, 5) * k.firstPersonFade(at);
        double open = Shells.ease((k.age() + 1.0D) / 3.0D);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.1D + 0.08D * open, 0.16D + 0.08D * open + 0.04D * cut).axis(facing)
                .segments(24).tint(COLD_IRON).alpha(alpha));
        k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(facing.multiply(0.01D)), 0.05D + 0.04D * open, 0.08D + 0.05D * open)
                .axis(facing).segments(20).tint(BRASS).alpha(alpha));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.6F), at.add(0.0D, 0.05D, 0.0D), 3, 0.08D, 0.02D);
            k.sound("minecraft:item.book.page_turn", 0.4D, 1.1D);
        }
    }

    /**
     * Seam Finder: once a study completes, a brass lens ring opens over the studied creature on the owner's client; the
     * seam hit snaps a warm-iron seam line across the contact, throws two brass chips and cracks like a shield.
     */
    static void seamFinder(CueKit k) {
        if ("study".equals(k.args().text("kind", "hit"))) {
            Vec3 at = k.vector("target", k.anchor());
            double open = Shells.ease((k.age() + 1.0D) / 4.0D);
            double alpha = k.envelope(3, 5);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.18D + 0.1D * open, 0.22D + 0.1D * open).axis(Vec3.UP).segments(32)
                    .tint(BRASS).alpha(alpha));
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.DISCOVERY_GLINT, 0.6F), at, 2, 0.1D, 0.0D);
            }
            return;
        }
        Vec3 heading = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Vec3 across = CueKit.side(heading);
        Vec3 at = k.anchor().subtract(heading.multiply(0.02D));
        Vec3 slant = across.add(Vec3.UP.multiply(0.6D)).normalize();
        MotionArt.thrust(k, 0, at.subtract(slant.multiply(0.25D)), at.add(slant.multiply(0.25D)), 0.03D, 0, 6, WARM_IRON);
        k.mesh(1, WorldMeshes.card(LINE, at.subtract(slant.multiply(0.2D)), new double[]{0.015D, 0.015D},
                new double[]{0.4D, 0.0D}).axis(slant).across(heading).tint(BRASS).alpha(k.envelope(1, 5)));
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.7F), at, heading.multiply(-1.0D), 35.0D, 2, 0.05D, 0.1D);
            if (k.flag("critical")) {
                k.scatter(k.brush("minecraft:crit"), at, 5, 0.12D, 0.15D);
            }
            k.sound("minecraft:item.shield.break", 0.35D, 1.4D);
        }
    }

    /**
     * Relic Settings: setting a relic closes a warm-iron ring round the hand with a ring of the relic's colour inside
     * it, at the smithing chime; a set piece whose power acts gives off a small ring and a mote of that colour.
     */
    static void relicSettings(CueKit k) {
        Rgb relic = k.color("relic", SkillMaterial.DISCOVERY_GLINT);
        Vec3 at = k.anchor();
        if ("set".equals(k.args().text("kind", "act"))) {
            double close = Shells.ease((k.age() + 1.0D) / 4.0D);
            double alpha = k.envelope(2, 6) * k.firstPersonFade(at);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.26D - 0.08D * close, 0.32D - 0.08D * close).axis(Vec3.UP)
                    .segments(32).tint(WARM_IRON).alpha(alpha));
            k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.02D, 0.0D), 0.12D, 0.16D).axis(Vec3.UP).segments(24)
                    .tint(relic.packed()).alpha(alpha));
            if (k.at(0)) {
                k.scatter(k.dust(relic, 0.8F), at, 5, 0.15D, 0.02D);
                k.sound("minecraft:block.smithing_table.use", 0.7D, 1.0D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.1D);
            }
            return;
        }
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.18D, 0.22D).axis(Vec3.UP).segments(24).tint(relic.packed())
                .alpha(0.6D * k.envelope(1, 5) * k.firstPersonFade(at)));
        if (k.at(0)) {
            k.scatter(k.dust(relic, 0.5F), at, 2, 0.12D, 0.01D);
        }
    }
}
