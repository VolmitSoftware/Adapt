package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Herbalism: Forest Keeper, Green Sap and Briar Haft. The axe draws the
 * action in bark; Herbalism draws what grows from it in leaf green.
 */
final class AxesHerbalismPairCues {
    private static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();
    private static final int MAX_FLECKS = 6;

    private AxesHerbalismPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("forest_keeper", 20, AxesHerbalismPairCues::forestKeeper);
        cues.cue("green_sap", 12, AxesHerbalismPairCues::greenSap);
        cues.cue("briar_haft", 14, AxesHerbalismPairCues::briarHaft);
    }

    /**
     * Forest Keeper. At the stump a sprout arcs in from the feller, {@code from}, and a ring of leaf strands opens round
     * the stump with the bone meal sound. With flag {@code tree}, at a sapling that grew: a green spiral climbs from the
     * ground to the new tree's {@code height} while a ring of leaves unfolds up the trunk, under the leaves place sound.
     */
    static void forestKeeper(CueKit k) {
        Vec3 ground = k.ground();
        if (k.flag("tree")) {
            double height = Math.max(1.0D, k.number("height", 5.0D));
            double grown = Math.min(1.0D, (k.age() + 1.0D) / 10.0D);
            double fade = k.envelope(2, 6);
            if (k.every(2) && k.age() <= 10) {
                k.spiral(k.dust(SkillMaterial.HERBALISM_LEAF, 0.6F), ground, Vec3.UP, 0.6D, height * grown, 2.0D, 10,
                        k.age() * 18.0D, 0.02D, 0.0D);
            }
            NatureLooks.wreath(k, 0, ground.add(0.0D, height * grown * 0.8D, 0.0D), 0.5D + 0.7D * grown, 0.5D, 0.7D * fade, LEAF);
            if (k.at(0)) {
                k.sound("minecraft:block.azalea_leaves.place", 0.8D, 0.9D);
            }
            return;
        }
        Vec3 from = k.vector("from", k.at(0.0D, 1.0D, 0.0D));
        if (k.age() < 8) {
            double t = k.age() / 7.0D;
            Vec3 at = from.add(ground.subtract(from).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.8D, 0.0D);
            if (k.firstPersonFade(at) > 0.5D) {
                k.point(k.dust(SkillMaterial.AXES_BARK, 0.5F), at, Vec3.ZERO);
            }
        }
        GearMeshes.shock(k, 0, GearMeshes.STRAND, LEAF, ground, 0.15D, 0.9D, 8, 10);
        if (k.at(8)) {
            k.cone(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), ground, Vec3.UP, 30.0D, 6, 0.05D, 0.12D);
            k.sound("minecraft:item.bone_meal.use", 0.7D, 1.1D);
        }
    }

    /**
     * Green Sap. Bark chips flick off the contact, then a few leaf flecks, more for a bigger {@code healed}, drift in a
     * low arc to the swinger's hand at {@code to}, and a soft bite plays as they arrive.
     */
    static void greenSap(CueKit k) {
        Vec3 contact = k.anchor();
        Vec3 to = k.vector("to", contact.add(0.0D, 0.0D, 1.0D));
        int flecks = Math.max(2, Math.min(MAX_FLECKS, (int) Math.round(k.number("healed", 1.0D) * 2.0D)));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.AXES_BARK, 0.5F), contact, 2, 0.1D, 0.04D);
        }
        double t = Math.min(1.0D, k.age() / 9.0D);
        for (int index = 0; index < flecks; index++) {
            double lag = Math.max(0.0D, Math.min(1.0D, t - index * 0.06D));
            double sway = Math.sin(lag * Math.PI + index) * 0.15D;
            Vec3 at = contact.add(to.subtract(contact).multiply(lag)).add(sway, Math.sin(Math.PI * lag) * 0.35D, -sway);
            if (lag < 1.0D && k.firstPersonFade(at) > 0.3D) {
                k.point(k.dust(SkillMaterial.HERBALISM_LEAF, 0.45F), at, Vec3.ZERO);
            }
        }
        if (k.at(9)) {
            k.sound("minecraft:entity.generic.eat", 0.2D, 1.3D);
        }
    }

    /**
     * Briar Haft. A ring of leaf blades rises from the impact out to {@code radius} over four ticks, the bushes' place
     * sound under it. With flag {@code wither}, where the ring stood: bark dust falls and the grass breaks.
     */
    static void briarHaft(CueKit k) {
        Vec3 ground = k.ground();
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        if (k.flag("wither")) {
            if (k.at(0)) {
                k.disc(k.dust(SkillMaterial.AXES_BARK, 0.7F), ground.add(0.0D, 0.3D, 0.0D), Vec3.UP, radius, 14, 0.02D, -0.02D);
                k.sound("minecraft:block.grass.break", 0.6D, 0.7D);
            }
            NatureLooks.sprouts(k, 0, ground, radius, 0.4D * (1.0D - Math.min(1.0D, k.age() / 8.0D)), 0.6D * k.envelope(0, 8), LEAF);
            return;
        }
        double grown = Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        NatureLooks.sprouts(k, 0, ground, radius * grown, 0.6D * grown, 0.8D * k.envelope(1, 8), LEAF);
        if (k.age() < 4) {
            k.ring(k.dust(SkillMaterial.HERBALISM_LEAF, 0.6F), ground.add(0.0D, 0.2D, 0.0D), radius * grown, 8, 0.02D, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.place", 1.0D, 0.9D);
        }
    }
}
