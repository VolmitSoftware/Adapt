package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Axes: Outrider's two flank cuts off a ridden mount, Bloodied Axe's draw from the struck creature into
 * each biting pet, and Hurled Hound's thrown pet and its landing smash. Taming's hide and gold carry the mount and the
 * pack, Axes' steel, bark and amber what the axe does.
 */
final class TamingAxesCues {
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    private static final int BARK = SkillMaterial.AXES_BARK.packed();
    private static final int AMBER = SkillMaterial.AXES_AMBER.packed();
    private static final Id STREAK = Shells.texture("streak");
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id WOLF_GROWL = Id.minecraft("entity.wolf.growl");
    private static final double SMASH_RADIUS = 3.0D;

    private TamingAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("outrider", 10, TamingAxesCues::outrider);
        cues.cue("bloodied_axe", 10, TamingAxesCues::bloodiedAxe);
        cues.cue("hurled_hound", 14, TamingAxesCues::hurledHound);
    }

    /** Two steel cuts run out from the mount's flanks at its middle; a gallop adds hoof dust behind. */
    static void outrider(CueKit k) {
        Vec3 forward = TamingPairCues.level(k.heading());
        Vec3 right = CueKit.side(forward);
        double reach = k.number("reach", 4.0D);
        int left = k.integer("left", 0);
        int rightHits = k.integer("right", 0);
        boolean gallop = k.flag("gallop");
        Vec3 hip = k.anchor();
        double drawn = Shells.ease((k.age() + 1.0D) / 3.0D);
        double fade = TamingPairCues.hold(k.age(), 4, 10);
        int slot = 0;
        for (int side = -1; side <= 1; side += 2) {
            int hits = side < 0 ? left : rightHits;
            Vec3 out = right.multiply(side);
            double length = reach * drawn * (hits > 0 ? 1.0D : 0.6D);
            if (fade > 0.0D) {
                k.mesh(slot++, WorldMeshes.ribbon(STREAK, hip.add(out.multiply(0.4D)), new Vec3[]{Vec3.ZERO,
                                out.multiply(length * 0.5D).add(forward.multiply(-0.15D)), out.multiply(length)},
                        new double[]{0.08D, 0.07D, 0.03D}).fades(1.0D, 0.8D, 0.0D).tint(STEEL).alpha(0.75D * fade));
                k.mesh(slot++, WorldMeshes.ribbon(STREAK, hip.add(out.multiply(0.4D)).add(0.0D, 0.06D, 0.0D),
                        new Vec3[]{Vec3.ZERO, out.multiply(length * 0.45D)}, new double[]{0.03D, 0.01D})
                        .fades(1.0D, 0.0D).tint(AMBER).alpha(0.6D * fade));
            }
            if (k.at(1) && hits > 0) {
                k.cone(k.brush("steel_spark").tint(SkillMaterial.AXES_STEEL), hip.add(out.multiply(reach * 0.6D)), out,
                        35.0D, Math.min(6, 2 + hits), 0.1D, 0.2D);
            }
        }
        if (gallop) {
            MotionArt.gust(k, slot, k.ground(), 0.3D, 1.2D, 0, 8, HIDE);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.85D);
            k.sound("minecraft:item.axe.scrape", 0.35D, 1.1D);
            if (gallop) {
                k.sound("minecraft:entity.horse.gallop", 0.4D, 1.0D);
            }
        }
    }

    /** A thin red draw from the struck creature into one pet, ending in a gold mend at its chest. */
    static void bloodiedAxe(CueKit k) {
        Vec3 pet = k.anchor().add(0.0D, k.number("height", 0.8D) * 0.6D, 0.0D);
        Vec3 from = k.vector("from", pet.add(k.heading()));
        Vec3 span = from.subtract(pet);
        double pulled = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = TamingPairCues.hold(k.age(), 5, 10);
        if (fade > 0.0D) {
            Vec3 start = span.multiply(1.0D - pulled);
            k.mesh(0, WorldMeshes.ribbon(STREAK, pet, new Vec3[]{start, start.multiply(0.5D).add(0.0D, 0.25D, 0.0D), Vec3.ZERO},
                    new double[]{0.03D, 0.04D, 0.05D}).fades(0.2D, 0.8D, 1.0D).tint(AMBER).alpha(0.7D * fade));
        }
        if (k.at(0)) {
            k.point(k.brush("minecraft:damage_indicator"), from, span.multiply(-0.05D));
        }
        if (k.at(4)) {
            MotionArt.impact(k, 1, pet, 0.25D, 4, 6, GOLD);
            k.scatter(k.brush("minecraft:heart"), pet.add(0.0D, 0.3D, 0.0D), 1, 0.1D, 0.02D);
        }
        if (k.at(0) && k.flag("sound")) {
            k.sound("minecraft:item.axe.scrape", 0.4D, 1.2D);
        }
        if (k.at(4) && k.flag("sound")) {
            k.sound("minecraft:entity.wolf.pant", 0.5D, 1.0D);
        }
    }

    /** A thrown pet's arc, then where it lands a bark crack, a dust ring and the pet's growl. */
    static void hurledHound(CueKit k) {
        if ("land".equals(k.args().text("kind", "launch"))) {
            land(k);
            return;
        }
        Vec3 from = k.anchor().add(0.0D, 0.45D, 0.0D);
        Vec3 span = k.vector("target", from.add(k.heading())).subtract(from);
        Vec3 flat = CueKit.flat(span);
        Vec3 along = flat.lengthSquared() < 1.0E-6D ? TamingPairCues.level(k.heading()) : flat.normalize();
        double reach = Math.min(Math.max(flat.length(), 1.0D), 16.0D);
        double lift = reach * 0.2D;
        double fade = TamingPairCues.hold(k.age(), 6, 14);
        k.mesh(0, WorldMeshes.ribbon(STREAK, from, new Vec3[]{Vec3.ZERO, along.multiply(reach * 0.3D).add(0.0D, lift, 0.0D),
                along.multiply(reach * 0.6D).add(0.0D, lift * 0.9D, 0.0D)}, new double[]{0.06D, 0.05D, 0.03D})
                .fades(1.0D, 0.6D, 0.0D).tint(HIDE).alpha(0.55D * fade));
        if (k.at(0)) {
            k.cone(k.brush("minecraft:cloud"), from, along.multiply(-1.0D), 25.0D, 3, 0.03D, 0.06D);
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.3D);
        }
    }

    private static void land(CueKit k) {
        double radius = k.number("radius", SMASH_RADIUS);
        Vec3 ground = k.ground();
        MotionArt.crack(k, 0, ground, Math.min(radius, 2.5D), 0, 12, BARK);
        MotionArt.gust(k, 1, ground, 0.3D, radius, 0, 10, HIDE);
        if (k.at(0)) {
            k.ring(k.block(k.id("block", DIRT)), ground.add(0.0D, 0.1D, 0.0D), Math.min(radius, 2.5D), 10, 0.12D, 0.15D);
            k.sound("minecraft:entity.generic.explode", 0.25D, 1.3D);
            Id species = k.id("species", null);
            k.sound(SpeciesSounds.of(species, SpeciesSounds.Voice.ANGRY).orElse(WOLF_GROWL), k.anchor(), 0.6D, 1.0D);
        }
    }
}
