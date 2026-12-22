package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Crafting: Assembly Golem, Scrap Hands and Powder Gallery. */
final class GolemancyCraftingCues {
    private static final int ASSEMBLY_TICKS = 12;
    private static final int SCRAP_TICKS = 12;
    private static final int SCRAP_FLIGHT = 10;
    private static final int POWDER_TICKS = 8;
    private static final Id BREAK = Id.minecraft("entity.item.break");

    private GolemancyCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("assembly_golem", ASSEMBLY_TICKS, GolemancyCraftingCues::assemblyGolem);
        cues.cue("scrap_hands", SCRAP_TICKS, GolemancyCraftingCues::scrapHands);
        cues.cue("powder_gallery", POWDER_TICKS, GolemancyCraftingCues::powderGallery);
    }

    /**
     * A craft at a framed table: a warm iron ring opens on the table top, a few crumbs of the result jump off it, and the
     * finished item lifts from the table into the golem's hands.
     */
    static void assemblyGolem(CueKit k) {
        Id item = k.id("item", Id.minecraft("crafting_table"));
        Vec3 hand = k.anchor().add(k.vector("hand", Vec3.UP));
        double out = Shells.ease((k.age() + 1.0D) / 6.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
        k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, k.at(0.0D, 0.02D, 0.0D), 0.08D + 0.12D * out, 0.22D + 0.2D * out).segments(20)
                .repeat(2.0D).tint(SkillMaterial.CRAFTING_WARM_IRON.packed()).alpha(0.75D * fade));
        if (k.at(0)) {
            k.cone(k.item(item), k.anchor(), Vec3.UP, 45.0D, 4, 0.05D, 0.12D);
            ItemFlight.launch(k, item, k.anchor(), hand, 8, 0.4D, 0.2D);
            k.sound("minecraft:ui.loom.take_result", 0.5D, 1.1D);
        }
    }

    /**
     * A golem's punch tears a piece off: a copper ring snaps at the contact point, the piece flies off away from the
     * golem and breaks in the air in a spray of its own crumbs.
     */
    static void scrapHands(CueKit k) {
        Id item = k.id("item", Id.minecraft("iron_helmet"));
        Vec3 end = k.anchor().add(k.vector("fling", Vec3.UP));
        double snap = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
        k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, k.anchor(), 0.05D + 0.15D * snap, 0.18D + 0.22D * snap).segments(18)
                .repeat(2.0D).tint(SkillMaterial.GOLEMANCY_COPPER.packed()).alpha(0.7D * fade * (1.0D - snap * 0.5D)));
        if (k.at(0)) {
            ItemFlight.launch(k, item, k.anchor(), end, SCRAP_FLIGHT, 0.5D, 0.6D);
        }
        if (k.at(SCRAP_FLIGHT - 1)) {
            k.scatter(k.item(item), end, 8, 0.15D, 0.08D);
            k.sound(BREAK, end, 0.7D, 1.0D);
        }
    }

    /**
     * A rocket leaves a golem: a spark ring opens at its raised arm, copper for a copper golem and iron otherwise, with a
     * short puff of smoke along the shot. The rocket's own launch and blast sounds are vanilla's.
     */
    static void powderGallery(CueKit k) {
        Vec3 aim = k.vector("aim", Vec3.UP);
        boolean copper = k.flag("copper");
        double out = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
        int rim = copper ? SkillMaterial.GOLEMANCY_COPPER.packed() : SkillMaterial.GOLEMANCY_IRON.packed();
        k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, k.anchor(), 0.05D + 0.1D * out, 0.15D + 0.2D * out).segments(16)
                .repeat(2.0D).tint(rim).alpha(0.7D * fade));
        k.mesh(1, WorldMeshes.disc(GolemArt.LIGHT, k.anchor(), 0.0D, 0.08D + 0.08D * out).segments(12)
                .tint(SkillMaterial.CRAFTING_SPARK.packed()).alpha(0.8D * fade * (1.0D - out)));
        if (k.at(0)) {
            k.cone(k.brush("minecraft:smoke", "minecraft:poof"), k.anchor(), aim, 20.0D, 3, 0.05D, 0.15D);
        }
    }
}
