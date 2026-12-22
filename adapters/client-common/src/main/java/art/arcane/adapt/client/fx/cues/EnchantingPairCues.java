package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Where an enchanting pair feeds its book: a mark left where the partner skill worked, then a violet ribbon of ink from
 * that spot into the book. The ruin table rune lives here too.
 */
final class EnchantingPairCues {
    static final int FEED_TRAVEL = 5;
    static final int ORE_LIFE = 13;
    static final int CATCH_LIFE = 13;
    static final int BRED_LIFE = 17;
    static final int RUIN_LIFE = 40;
    static final double HIP = 0.9D;
    private static final Id STONE = Id.minecraft("stone");
    private static final int VIOLET = SkillMaterial.ENCHANTING_INK.packed();

    private EnchantingPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("ore_feed", ORE_LIFE, EnchantingPairCues::ore);
        cues.cue("catch_feed", CATCH_LIFE, EnchantingPairCues::caught);
        cues.cue("bred_feed", BRED_LIFE, EnchantingPairCues::bred);
        cues.cue("ruin_attune", RUIN_LIFE, EnchantingPairCues::ruin);
    }

    /** The ore's own colour glints in the hole and two chips of it drop to the floor. */
    static void ore(CueKit k) {
        Rgb tint = k.color("ore", SkillMaterial.ENCHANTING_EXPERIENCE);
        GearMeshes.glint(k, 0, tint.packed(), k.anchor(), 0.12D, 0, 4);
        TradeArt.chipsOut(k, 1, k.anchor(), Vec3.UP, k.id("block", STONE),
                TradeArt.Chips.settle(2, 0.04D, 0.08D, k.anchor().y() - 0.5D + 0.03D).size(0.07D, 0.07D), k.age(), ORE_LIFE - 1);
        EnchantedInk.feed(k, 3, 2, FEED_TRAVEL, true);
    }

    /** Foam opens where the hook broke the surface, a bead lifts off it, and the ink travels the line home. */
    static void caught(CueKit k) {
        Vec3 surface = new Vec3(k.anchor().x(), k.number("surface", k.anchor().y()) + 0.01D, k.anchor().z());
        double open = Shells.ease((k.age() + 1.0D) / 6.0D);
        double fade = hold(k.age(), 6, 12);
        if (fade > 0.0D) {
            double outer = 0.2D + 0.25D * open;
            k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, surface, outer * 0.75D, outer).segments(32)
                    .tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(0.7D * fade));
            k.mesh(1, WorldMeshes.disc(MeshArt.BAND, surface.add(0.0D, -0.002D, 0.0D), 0.0D, outer * 0.75D).segments(24)
                    .tint(SkillMaterial.SEABORNE_WATER.packed()).alpha(0.3D * fade));
            k.mesh(2, WorldMeshes.sphere(MeshArt.BAND, surface.add(0.0D, 0.3D * open, 0.0D), 0.05D, 6, 0.0D, 1.0D).segments(8)
                    .tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(0.8D * fade));
        }
        EnchantedInk.feed(k, 3, 1, catchTravel(EnchantedInk.knot(k, 3).subtract(EnchantedInk.knot(k, 0)).length()), true);
    }

    /** Ticks the ink takes up a fishing line {@code distance} blocks long: longer lines take longer, up to six. */
    static int catchTravel(double distance) {
        return (int) Math.max(3, Math.min(6, Math.ceil(distance / 1.5D)));
    }

    /** Crumbs of the feed fall from both parents' mouths, and the ink rises off the calf. */
    static void bred(CueKit k) {
        int slot = 0;
        for (String parent : new String[]{"mother", "father"}) {
            Vec3 feet = k.entity(parent);
            if (feet != null) {
                Vec3 toChild = level(k.anchor().subtract(feet), new Vec3(0.0D, 0.0D, 1.0D));
                Vec3 ground = k.groundAt(feet);
                crumbs(k, slot, feet.add(toChild.multiply(0.45D)).add(0.0D, 0.75D, 0.0D), ground == null ? feet.y() + 0.02D : ground.y());
            }
            slot += 3;
        }
        EnchantedInk.feed(k, 6, 2, FEED_TRAVEL, true);
    }

    private static void crumbs(CueKit k, int slot, Vec3 mouth, double floor) {
        double fall = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        double alpha = hold(k.age(), 8, 16);
        if (alpha <= 0.0D) {
            return;
        }
        for (int crumb = 0; crumb < 3; crumb++) {
            double angle = crumb * 2.1D + mouth.x() * 3.0D;
            Vec3 drift = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle)).multiply(0.06D + 0.03D * crumb);
            Vec3 at = new Vec3(mouth.x(), mouth.y() - (mouth.y() - floor) * fall * fall, mouth.z()).add(drift.multiply(fall));
            int tint = crumb == 2 ? SkillMaterial.TAMING_HIDE.packed() : SkillMaterial.TAMING_GOLD.packed();
            k.mesh(slot + crumb, WorldMeshes.box(at, new Transform(Vec3.ZERO, Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) angle),
                    new Vec3(0.04D, 0.03D, 0.04D), Quat.IDENTITY)).tint(tint).alpha(alpha));
        }
    }

    /** A rune inks itself into the lid of the looted chest, a brass glint sets it, and it fades. */
    static void ruin(CueKit k) {
        Vec3 lid = k.at(0.0D, 0.01D, 0.0D);
        double alpha = Math.min(Shells.ease((k.age() + 1.0D) / 6.0D), hold(k.age(), 30, 40));
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.card(GolemArt.GLYPH, lid, new double[]{0.2D, 0.2D}, new double[]{0.2D, -0.2D})
                    .axis(new Vec3(1.0D, 0.0D, 0.0D)).across(new Vec3(0.0D, 0.0D, 1.0D)).tint(VIOLET).alpha(alpha));
        }
        GearMeshes.glint(k, 1, SkillMaterial.DISCOVERY_BRASS.packed(), lid.add(0.0D, 0.06D, 0.0D), 0.12D, 6, 4);
    }

    /** Full strength until {@code until}, easing to nothing by {@code goneBy}. */
    static double hold(int age, int until, int goneBy) {
        if (age < until) {
            return 1.0D;
        }
        return Shells.ease((goneBy - age) / (double) Math.max(1, goneBy - until));
    }

    /** The level heading of a Minecraft yaw in degrees: 0 faces +z, 90 faces -x. */
    static Vec3 heading(double yaw) {
        double radians = Math.toRadians(yaw);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    static Vec3 level(Vec3 vector, Vec3 fallback) {
        return GearMeshes.unit(vector == null ? null : CueKit.flat(vector), fallback);
    }

    /** The turn that lays a part's y axis along {@code along}. */
    static Quat pointing(Vec3 along) {
        Vec3 y = GearMeshes.unit(along, Vec3.UP);
        Vec3 x = Math.abs(y.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP.cross(y).normalize();
        Vec3 z = x.cross(y).normalize();
        return DisplayRig.basis(x, y, z);
    }

    /** The turn that lays a part's z axis along {@code facing}, its y axis as near up as it goes. */
    static Quat facing(Vec3 facing) {
        Vec3 z = GearMeshes.unit(facing, new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 x = Math.abs(z.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP.cross(z).normalize();
        Vec3 y = z.cross(x).normalize();
        return DisplayRig.basis(x, y, z);
    }
}
