package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Crafting: crop juice dripping onto an arrowhead that takes the effect's colour,
 * crop leaves bursting off a tempered reforge, and a green poultice pressed to the chest that weeps sap and shimmers
 * while it heals.
 */
final class HerbalismCraftingCues {
    private static final int FLETCH_TICKS = 12;
    private static final int TEMPER_TICKS = 14;
    private static final int POULTICE_TICKS = 20;
    private static final int MOST_SHAFTS = 3;
    private static final int ARROWS_PER_SHAFT = 8;
    private static final double CHEST = 1.1D;
    private static final int TEMPER_LEAVES = 6;

    private HerbalismCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("fieldfletch", FLETCH_TICKS, HerbalismCraftingCues::fieldfletch);
        cues.cue("herbal_temper", TEMPER_TICKS, HerbalismCraftingCues::herbalTemper);
        cues.timed("green_poultice", POULTICE_TICKS, HerbalismCraftingCues::greenPoultice);
    }

    /** Shafts drawn for {@code arrows} fletched arrows: one per eight, up to three. */
    static int shafts(int arrows) {
        return Math.max(1, Math.min(MOST_SHAFTS, arrows / ARROWS_PER_SHAFT));
    }

    /**
     * A bead of the crop's juice falls onto each arrowhead held at the hand; the heads take the effect's colour as it
     * lands and a few motes of it lift off.
     */
    private static void fieldfletch(CueKit k) {
        Rgb juice = HerbalismArt.foodTint(k.id("crop", null));
        Rgb effect = HerbalismBrewingCues.effectTint(k.id("effect", null));
        int shafts = shafts(k.integer("count", ARROWS_PER_SHAFT));
        Vec3 heading = CueKit.flat(k.heading());
        Vec3 across = CueKit.side(heading);
        double fade = k.envelope(3, 5) * k.firstPersonFade(k.anchor());
        double fall = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 5.0D));
        int slot = 0;
        for (int shaft = 0; shaft < shafts; shaft++) {
            Vec3 base = k.anchor().add(across.multiply((shaft - (shafts - 1) / 2.0D) * 0.08D));
            Vec3 head = base.add(heading.multiply(0.22D));
            k.mesh(slot++, WorldMeshes.band(MeshArt.BAND, base, 0.015D, 0.0D, 0.22D).axis(heading)
                    .tint(SkillMaterial.CRAFTING_COLD_IRON.packed()).alpha(0.8D * fade));
            Rgb tip = fall >= 1.0D ? effect : SkillMaterial.CRAFTING_COLD_IRON;
            k.mesh(slot++, HerbalismArt.bead(head, 0.03D, tip.packed(), 0.9D * fade));
            if (fall < 1.0D) {
                k.mesh(slot++, HerbalismArt.bead(head.add(0.0D, 0.25D * (1.0D - fall), 0.0D), 0.025D, juice.packed(),
                        0.85D * fade));
            }
        }
        if (k.at(5)) {
            k.scatter(k.dust(effect, 0.6F), k.anchor().add(heading.multiply(0.22D)), 3, 0.08D, 0.01D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.ink_sac.use", 0.5D, 1.3D);
        }
    }

    /** Leaves of the crop burst off the taken piece round a spark ring that opens and fades. */
    private static void herbalTemper(CueKit k) {
        Id crop = k.id("crop", null);
        Rgb leaf = HerbalismArt.foodTint(crop);
        Vec3 heading = CueKit.flat(k.heading());
        Vec3 across = CueKit.side(heading);
        double fade = k.envelope(2, 6) * k.firstPersonFade(k.anchor());
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, k.anchor(), 0.1D + 0.25D * open, 0.0D, 0.03D).axis(heading)
                .tint(SkillMaterial.CRAFTING_SPARK.packed()).alpha(0.6D * fade * (1.0D - 0.5D * open)));
        for (int petal = 0; petal < TEMPER_LEAVES; petal++) {
            double angle = 360.0D * petal / TEMPER_LEAVES + 25.0D * open;
            Vec3 out = across.multiply(Math.cos(Math.toRadians(angle))).add(0.0D, Math.sin(Math.toRadians(angle)), 0.0D);
            Vec3 at = k.anchor().add(out.multiply(0.12D + 0.3D * open)).add(0.0D, -0.15D * open * open, 0.0D);
            k.mesh(1 + petal, HerbalismArt.leaf(at, out, heading, 0.12D, leaf.packed(), 0.85D * fade));
        }
        if (k.at(0)) {
            if (crop != null) {
                k.scatter(k.item(crop), k.anchor(), 4, 0.12D, 0.04D);
            }
            k.sound("minecraft:block.smithing_table.use", 0.8D, 1.1D);
        }
    }

    /**
     * A green pad on the chest weeps sap that drips to the ground, petals fall from it, and a pale band climbs the body
     * over the heal.
     */
    private static void greenPoultice(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, CHEST, 0.0D);
        Vec3 heading = CueKit.flat(k.heading());
        Vec3 pad = chest.add(heading.multiply(0.3D));
        double fade = k.envelope(3, 6) * k.firstPersonFade(pad);
        int leaf = SkillMaterial.HERBALISM_LEAF.packed();
        k.mesh(0, HerbalismArt.leaf(pad, Vec3.UP, CueKit.side(heading), 0.22D, leaf, 0.8D * fade));
        double climb = Shells.ease(k.progress());
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, 0.2D + 1.4D * climb, 0.0D), 0.45D, 0.0D, 0.06D)
                .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(0.35D * fade * (1.0D - climb)));
        if (k.every(4)) {
            k.point(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), pad.add(0.0D, -0.1D, 0.0D), new Vec3(0.0D, -0.06D, 0.0D));
        }
        if (k.at(2) || k.at(9)) {
            k.point(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves").tint(SkillMaterial.HERBALISM_POLLEN), pad,
                    new Vec3(0.0D, -0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.moss.place", 0.8D, 1.0D);
            k.sound("minecraft:item.bottle.fill", 0.3D, 1.3D);
        }
    }
}
