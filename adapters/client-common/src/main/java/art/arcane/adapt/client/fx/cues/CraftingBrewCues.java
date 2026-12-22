package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Crafting leading Brewing: the bench's warm iron worked into the potion's own colour. */
final class CraftingBrewCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id BREAD = Id.minecraft("bread");
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();

    private CraftingBrewCues() {
    }

    static void register(CueSet cues) {
        cues.cue("brewed_rations", 10, CraftingBrewCues::brewedRations);
        cues.cue("laced_steel", 10, CraftingBrewCues::lacedSteel);
        cues.cue("steeped_lining", 10, CraftingBrewCues::steepedLining);
    }

    /**
     * Brewed Rations: at the bench a warm-iron ring opens and a ring of the potion's colour pours inside it, drops of
     * the potion fall and crumbs of the food hop; eating lets a small swirl of the colour rise from the mouth.
     */
    static void brewedRations(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        Id food = k.id("item", BREAD);
        Vec3 at = k.anchor();
        if ("eat".equals(k.args().text("kind", "craft"))) {
            if (k.at(0)) {
                k.scatter(k.dust(potion, 0.8F), at.add(0.0D, 0.4D, 0.0D), 5, 0.12D, 0.02D);
            }
            return;
        }
        double open = Shells.ease((k.age() + 1.0D) / 4.0D);
        double alpha = k.envelope(2, 6) * k.firstPersonFade(at);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.14D + 0.2D * open, 0.2D + 0.2D * open).axis(Vec3.UP).segments(32)
                .tint(WARM_IRON).alpha(alpha));
        if (k.age() >= 2) {
            k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.03D, 0.0D), 0.08D + 0.12D * open, 0.12D + 0.12D * open)
                    .axis(Vec3.UP).segments(24).tint(potion.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.dust(potion, 0.9F), at.add(0.0D, 0.3D, 0.0D), 6, 0.1D, 0.01D);
            k.scatter(k.item(food), at, 3, 0.12D, 0.04D);
            k.sound("minecraft:item.bottle.empty", 0.7D, 1.2D);
        }
    }

    /**
     * Laced Steel: coating a weapon runs a streak of the potion's colour along the aim from the hand with drops falling
     * off it behind a brewing hiss; each hit flashes a small ring of the colour at the target and throws a puff of it.
     */
    static void lacedSteel(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        Vec3 heading = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
        Vec3 at = k.anchor();
        if ("coat".equals(k.args().text("kind", "hit"))) {
            MotionArt.thrust(k, 0, at, at.add(heading.multiply(0.9D)).add(0.0D, 0.1D, 0.0D), 0.04D, 0, 4, potion.packed());
            MotionArt.thrust(k, 1, at, at.add(heading.multiply(0.4D)), 0.02D, 0, 3, WARM_IRON);
            if (k.at(0)) {
                k.scatter(k.dust(potion, 0.9F), at.add(heading.multiply(0.4D)), 6, 0.08D, 0.01D);
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.4D);
            }
            if (k.at(3)) {
                k.scatter(k.dust(potion, 0.7F), at.add(heading.multiply(0.4D)).add(0.0D, -0.1D, 0.0D), 3, 0.06D, 0.0D);
            }
            return;
        }
        k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.12D, 0.2D).axis(heading).segments(24).tint(potion.packed())
                .alpha(k.envelope(1, 5)));
        if (k.at(0)) {
            k.cone(k.dust(potion, 0.9F), at, heading.multiply(-1.0D), 40.0D, 6, 0.05D, 0.12D);
            k.sound("minecraft:entity.splash_potion.break", 0.3D, 1.6D);
        }
    }

    /**
     * Steeped Lining: steeping closes a warm-iron ring and a ring of the potion's colour round the piece with a brewing
     * hiss; while worn the piece lets a faint drift of the colour rise off the body every few seconds.
     */
    static void steepedLining(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        int slot = Math.max(0, Math.min(3, k.integer("slot", 0)));
        Vec3 at = k.anchor();
        if ("steep".equals(k.args().text("kind", "drift"))) {
            double close = Shells.ease((k.age() + 1.0D) / 4.0D);
            double alpha = k.envelope(2, 6) * k.firstPersonFade(at);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.3D - 0.1D * close, 0.38D - 0.1D * close).axis(Vec3.UP).segments(32)
                    .tint(WARM_IRON).alpha(alpha));
            k.mesh(1, WorldMeshes.disc(EDGE_RING, at.add(0.0D, 0.03D, 0.0D), 0.2D - 0.08D * close, 0.26D - 0.08D * close)
                    .axis(Vec3.UP).segments(28).tint(potion.packed()).alpha(alpha));
            if (k.at(0)) {
                k.scatter(k.dust(potion, 0.8F), at, 8, 0.2D, 0.02D);
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.2D);
            }
            return;
        }
        if (k.at(0) || k.at(5)) {
            double angle = slot * Math.PI / 2.0D + k.age() * 0.6D;
            Vec3 side = new Vec3(Math.cos(angle) * 0.25D, 0.0D, Math.sin(angle) * 0.25D);
            k.scatter(k.dust(potion, 0.7F), at.add(side), 3, 0.08D, 0.015D);
        }
    }
}
