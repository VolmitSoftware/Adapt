package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Herbalism: Full Bellies' ribbon from the owner's belly to the pet that took the hit, Grazing Herd's
 * sprouts under an animal a pulse touched, and Fed for War's crumbs flying from the owner to each pet. Taming's hide and
 * gold carry the pet, Herbalism's leaf and pollen carry the food and growth.
 */
final class TamingHerbalismCues {
    private static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final Id STREAK = Shells.texture("streak");
    private static final Id BREAD = Id.minecraft("bread");
    private static final double ARC = 0.3D;
    private static final double CRUMB_ARC = 0.5D;
    private static final double CRUMB_STEPS = 9.0D;
    private static final int RING_IN = 3;
    private static final int RING_OUT = 6;

    private TamingHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.cue("full_bellies", 14, TamingHerbalismCues::fullBellies);
        cues.cue("grazing_herd", 16, TamingHerbalismCues::grazingHerd);
        cues.cue("fed_for_war", 18, TamingHerbalismCues::fedForWar);
    }

    /** A leaf ribbon runs from the owner's belly to the pet and a ring of leaves rises under it as the hit is paid. */
    static void fullBellies(CueKit k) {
        Vec3 pet = k.anchor();
        Vec3 from = k.vector("from", null);
        double fade = TamingPairCues.hold(k.age(), 4, 12);
        if (from != null && fade > 0.0D) {
            double drawn = Shells.ease((k.age() + 1.0D) / 4.0D);
            Vec3 toPet = pet.subtract(from);
            k.mesh(0, WorldMeshes.ribbon(STREAK, from, new Vec3[]{Vec3.ZERO, toPet.multiply(0.5D * drawn).add(0.0D, ARC, 0.0D),
                            toPet.multiply(drawn)}, new double[]{0.08D, 0.07D, 0.03D})
                    .fades(1.0D, 0.7D, 0.0D).tint(LEAF).alpha(0.7D * fade));
            k.mesh(1, WorldMeshes.ribbon(STREAK, from.add(0.0D, 0.04D, 0.0D), new Vec3[]{Vec3.ZERO, toPet.multiply(0.45D * drawn)},
                            new double[]{0.03D, 0.01D})
                    .fades(1.0D, 0.0D).tint(HIDE).alpha(0.55D * fade));
        }
        double ring = GearMeshes.life(k, RING_IN, RING_OUT);
        if (ring > 0.0D) {
            double reach = 0.35D + 0.4D * Shells.ease((k.age() + 1.0D) / 8.0D);
            k.mesh(2, WorldMeshes.disc(BlockingCues.EDGE_RING, k.ground().add(0.0D, 0.04D, 0.0D), reach * 0.7D, reach)
                    .axis(Vec3.UP).segments(24).tint(LEAF).alpha(0.5D * ring));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:happy_villager"), pet, 3, 0.25D, 0.02D);
            k.sound("minecraft:entity.generic.eat", 0.25D, 1.3D);
        }
    }

    /** Sprouts rise round an animal a pulse aged; a twin gets a wider ring and a brighter puff. */
    static void grazingHerd(CueKit k) {
        boolean twin = "twin".equals(k.args().text("kind", "age"));
        double ring = GearMeshes.life(k, RING_IN, RING_OUT);
        Vec3 foot = k.ground();
        if (ring > 0.0D) {
            double reach = (twin ? 0.5D : 0.3D) + (twin ? 0.7D : 0.5D) * Shells.ease((k.age() + 1.0D) / 10.0D);
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, foot.add(0.0D, 0.04D, 0.0D), reach * 0.7D, reach)
                    .axis(Vec3.UP).segments(28).tint(LEAF).alpha(0.5D * ring));
            if (twin) {
                k.mesh(1, WorldMeshes.disc(BlockingCues.EDGE_RING, foot.add(0.0D, 0.05D, 0.0D), reach * 0.35D, reach * 0.5D)
                        .axis(Vec3.UP).segments(20).tint(GOLD).alpha(0.45D * ring));
            }
        }
        if (k.at(0)) {
            Vec3 top = foot.add(0.0D, Math.max(0.4D, k.number("tall", 1.0D)), 0.0D);
            k.cone(k.brush("sprout").tint(SkillMaterial.HERBALISM_LEAF), foot.add(0.0D, 0.1D, 0.0D), Vec3.UP, 25.0D,
                    twin ? 5 : 3, 0.04D, 0.09D);
            k.scatter(k.brush("minecraft:happy_villager"), top, twin ? 5 : 2, 0.3D, 0.02D);
            k.sound("minecraft:entity.cow.ambient", 0.25D, twin ? 1.6D : 1.3D);
        }
    }

    /** Crumbs of the food fly from the owner to the pet, burst over it, and a gold ring marks the buff. */
    static void fedForWar(CueKit k) {
        Id item = k.id("item", BREAD);
        Vec3 pet = k.anchor();
        Vec3 from = k.vector("from", null);
        if (from != null && k.during(0, 8) && k.every(2)) {
            double along = (k.age() + 1.0D) / CRUMB_STEPS;
            Vec3 toPet = pet.subtract(from);
            Vec3 crumb = from.add(toPet.multiply(along)).add(0.0D, Math.sin(Math.PI * along) * CRUMB_ARC, 0.0D);
            k.point(k.item(item), crumb, toPet.multiply(0.03D));
        }
        double ring = GearMeshes.life(k, RING_IN, RING_OUT);
        if (ring > 0.0D) {
            double reach = 0.4D + 0.5D * Shells.ease((k.age() + 1.0D) / 12.0D);
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, k.ground().add(0.0D, 0.04D, 0.0D), reach * 0.75D, reach)
                    .axis(Vec3.UP).segments(28).tint(GOLD).alpha(0.55D * ring));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.4D, 1.1D);
        }
        if (k.at(8)) {
            k.scatter(k.item(item), pet, 5, 0.25D, 0.04D);
            k.sound("minecraft:entity.wolf.ambient", 0.5D, 1.2D);
        }
    }
}
