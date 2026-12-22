package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Nether leading Brewing: Sulphur Pool's soul fire patch, Skull Flask's flight and Burning Draught's ring of fire. */
final class NetherPairCuesE {
    static final int POOL_TICKS = 100;
    static final int THROW_TICKS = 12;
    static final int RING_TICKS = 14;
    private static final int POOL_IN = 4;
    private static final int POOL_OUT = 6;
    private static final double CHEST = 1.0D;

    private NetherPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.timed("sulphur_pool", POOL_TICKS, NetherPairCuesE::sulphurPool);
        cues.cue("skull_flask_throw", THROW_TICKS, NetherPairCuesE::skullFlaskThrow);
        cues.cue("burning_draught", RING_TICKS, NetherPairCuesE::burningDraught);
    }

    /**
     * Sulphur Pool. A standing ring of soul flame the size of the patch, with a glass-coloured ring on the ground inside
     * it for a helpful potion and soul flame tongues across the floor for a harmful one.
     */
    static void sulphurPool(CueKit k) {
        double radius = Math.max(1.0D, Math.min(8.0D, k.number("radius", 3.0D)));
        boolean harmful = k.flag("harmful");
        double strength = k.envelope(POOL_IN, POOL_OUT);
        if (strength <= 0.0D) {
            return;
        }
        Vec3 floor = k.ground();
        double fade = strength * k.firstPersonFade(floor);
        GearMeshes.fence(k, 0, GearMeshes.SOUL_FLAME, GearMeshes.WHITE, floor.add(0.0D, 0.02D, 0.0D), radius,
                0.8D * Shells.ease((k.age() + 1.0D) / POOL_IN), 4.0D, k.age() * 0.004D, fade);
        ElementLooks.ring(k, 1, floor.add(0.0D, 0.03D, 0.0D), Vec3.UP, radius * 0.9D, 0.14D, 0.7D * fade,
                SkillMaterial.BREWING_GLASS.packed());
        if (harmful) {
            ElementLooks.flames(k, 2, floor, radius * 0.6D, 0.45D * fade, fade, true);
        }
        if (k.every(8) && strength > 0.3D) {
            k.point(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"),
                    floor.add(k.gauss(radius * 0.4D), 0.2D, k.gauss(radius * 0.4D)), new Vec3(0.0D, 0.04D, 0.0D));
        }
        if (k.at(0)) {
            k.ring(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), floor.add(0.0D, 0.1D, 0.0D), radius, k.count(14),
                    0.2D, 0.03D);
            k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
        }
    }

    /** Skull Flask's throw. A streak of the potion's colour trails the skull off the hand, with a quiet wither shot. */
    static void skullFlaskThrow(CueKit k) {
        Vec3 direction = k.vector("direction", k.heading());
        Vec3 heading = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Rgb tint = k.color("tint", SkillMaterial.BREWING_GLASS);
        double fade = k.envelope(1, 6);
        double run = Shells.ease((k.age() + 1.0D) / 4.0D);
        Vec3 from = k.anchor();
        Looks.tether(k, 0, from, from.add(heading.multiply(3.0D * run)), 0.1D, fade, tint.packed());
        if (k.at(0)) {
            k.cone(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), from, heading, 20.0D, k.count(4), 0.05D, 0.12D);
            k.sound("minecraft:entity.wither.shoot", 0.3D, 1.6D);
        }
    }

    /**
     * Burning Draught. A ring of flame spreads from chest height out to the nova's radius with soul flame inside it,
     * embers thrown off the ring and a blaze shot as it goes.
     */
    static void burningDraught(CueKit k) {
        if (k.age() >= RING_TICKS) {
            return;
        }
        double radius = Math.max(1.0D, Math.min(8.0D, k.number("radius", 4.0D)));
        int hits = Math.max(0, Math.min(6, k.integer("hits", 0)));
        double run = Shells.ease((k.age() + 1.0D) / 7.0D);
        double fade = k.envelope(1, 6);
        Vec3 chest = k.at(0.0D, CHEST, 0.0D);
        ElementLooks.ring(k, 0, chest, Vec3.UP, radius * run, 0.3D, 0.9D * fade, SkillMaterial.NETHER_EMBER.packed());
        ElementLooks.ring(k, 1, chest, Vec3.UP, radius * run * 0.7D, 0.18D, 0.7D * fade, SkillMaterial.NETHER_SOUL.packed());
        Vec3 floor = k.ground();
        ElementLooks.flames(k, 2, floor, radius * run * 0.85D, (0.4D + 0.08D * hits) * fade, fade, false);
        if (k.at(0)) {
            k.ring(k.brush("adapt:ember", "minecraft:flame"), chest, 0.6D, k.count(14), 0.35D, 0.06D);
            k.sound("minecraft:entity.blaze.shoot", 0.7D, 0.9D);
        }
        if (k.at(3)) {
            k.scatter(k.brush("adapt:ash_fall", "minecraft:smoke"), chest, k.count(6), radius * 0.4D, 0.04D);
        }
    }
}
