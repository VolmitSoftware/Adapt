package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Enchanting: Soul Kindling's blue flames and experience burst, Kindled Blade's burning weapon and
 * Soulbrand's ring of soul fire.
 */
final class NetherPairCuesG {
    static final int KINDLING_TICKS = 16;
    static final int BLADE_TICKS = 120;
    static final int BRAND_TICKS = 12;
    private static final double BODY = 1.0D;
    private static final double BLADE_LENGTH = 0.9D;

    private NetherPairCuesG() {
    }

    static void register(CueSet cues) {
        cues.timed("soul_kindling", KINDLING_TICKS, NetherPairCuesG::soulKindling);
        cues.timed("kindled_blade", BLADE_TICKS, NetherPairCuesG::kindledBlade);
        cues.cue("soulbrand", BRAND_TICKS, NetherPairCuesG::soulbrand);
    }

    /**
     * Soul Kindling. A struck creature burns in blue soul flames standing round its feet for as long as the sear
     * lasts; a kill that pays extra experience ends in a ring of experience green rising off the body with a heap of
     * soul wisps.
     */
    static void soulKindling(CueKit k) {
        if (k.flag("xp")) {
            experience(k);
            return;
        }
        double strength = Math.min(k.envelope(3, 5), 1.0D) * k.firstPersonFade(k.ground());
        ElementLooks.flames(k, 0, k.ground(), 0.4D, 1.1D * strength, strength, true);
        if (k.every(6) && strength > 0.2D) {
            k.point(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), k.at(k.gauss(0.2D), 0.9D, k.gauss(0.2D)),
                    new Vec3(0.0D, 0.05D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.burn", 0.25D, 1.3D);
        }
    }

    private static void experience(CueKit k) {
        Vec3 chest = k.at(0.0D, BODY, 0.0D);
        double fade = k.envelope(1, 6);
        Looks.wave(k, 0, k.ground(), 0.3D, 1.4D, 0, 8, 4, SkillMaterial.ENCHANTING_EXPERIENCE.packed());
        if (k.age() < 8 && k.every(2)) {
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), chest, k.count(4), 0.35D, 0.05D);
            k.point(k.brush("minecraft:enchant"), chest.add(k.gauss(0.3D), 0.3D, k.gauss(0.3D)),
                    new Vec3(0.0D, 0.08D * fade, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.9D, 0.8D);
        }
    }

    /**
     * Kindled Blade. Flame wisps run along the held weapon for the length of the burst and fade with it; each hit
     * throws a small tongue of flame from the struck creature.
     */
    static void kindledBlade(CueKit k) {
        if (k.flag("hit")) {
            double strength = k.envelope(1, 4);
            ElementLooks.flames(k, 0, k.ground(), 0.3D, 0.6D * strength, strength, false);
            return;
        }
        Vec3 head = k.toolHead();
        Vec3 axis = k.toolAxis();
        double fade = k.envelope(3, 8) * k.firstPersonFade(head);
        Looks.tether(k, 0, head, head.add(axis.multiply(BLADE_LENGTH)), 0.05D, 0.8D * fade,
                SkillMaterial.NETHER_EMBER.packed());
        if (k.every(2) && fade > 0.2D) {
            Vec3 along = head.add(axis.multiply(BLADE_LENGTH * ((k.age() * 37 % 10) / 10.0D)));
            k.point(k.brush("adapt:ember", "minecraft:flame"), along, new Vec3(0.0D, 0.04D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.2D);
            k.sound("minecraft:item.firecharge.use", 0.5D, 1.1D);
        }
    }

    /**
     * Soulbrand. The body flashes blue, a ring of soul flame runs out to the burst radius and the ground inside it
     * scorches; a chained burst is quieter so a crowd does not roar.
     */
    static void soulbrand(CueKit k) {
        double radius = Math.max(1.0D, Math.min(8.0D, k.number("radius", 3.0D)));
        boolean chain = k.flag("chain");
        Vec3 floor = k.ground();
        double strength = k.envelope(2, 6) * k.firstPersonFade(floor);
        Looks.wave(k, 0, floor, 0.4D, radius, 0, 7, 5, SkillMaterial.NETHER_SOUL.packed());
        ElementLooks.flames(k, 2, floor, radius * 0.9D * Shells.ease((k.age() + 1.0D) / 5.0D), 0.5D * strength, strength, true);
        if (k.at(0)) {
            Vec3 body = k.at(0.0D, BODY, 0.0D);
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), body, k.count(chain ? 6 : 10), 0.4D, 0.12D);
            k.sound("minecraft:block.enchantment_table.use", chain ? 0.35D : 0.7D, 1.4D);
            k.sound("minecraft:entity.blaze.shoot", chain ? 0.15D : 0.3D, 0.8D);
        }
    }
}
