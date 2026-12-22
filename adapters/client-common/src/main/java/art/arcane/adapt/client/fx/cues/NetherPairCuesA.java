package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Nether leading Agility: Cinder Wake's burning lane, Brimstone Dash's burst and the Thermals heat column. */
final class NetherPairCuesA {
    private static final Id EMBER = Shells.texture("ember");
    private static final Id GUST = Shells.texture("gust");
    static final int WAKE_TICKS = 60;
    static final int BURST_TICKS = 10;
    static final int THERMAL_TICKS = 12;
    /** Ticks the dash streak takes to burn out behind the burst. */
    private static final int STREAK_TICKS = 5;

    private NetherPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.timed("cinder_wake", WAKE_TICKS, NetherPairCuesA::cinderWake);
        cues.cue("brimstone_dash", BURST_TICKS, NetherPairCuesA::brimstoneDash);
        cues.cue("thermals", THERMAL_TICKS, NetherPairCuesA::thermals);
    }

    /**
     * Cinder Wake. A wake point is a disc of soul fire on the ground that cools from soul blue to crust over its life,
     * with low soul flame tongues and a lava fleck as it lands. A seared creature carries a ring of soul flame at its
     * feet for the sear's length.
     */
    static void cinderWake(CueKit k) {
        if (k.flag("seared")) {
            seared(k);
            return;
        }
        Vec3 floor = k.ground();
        double radius = k.number("radius", 1.0D);
        double strength = k.envelope(3, 8) * k.firstPersonFade(floor);
        int tint = NetherFootCues.mix(SkillMaterial.NETHER_SOUL, SkillMaterial.NETHER_CRUST, k.progress()).packed();
        k.mesh(0, WorldMeshes.disc(EMBER, floor, 0.0D, radius * 0.8D).segments(32).tint(tint).alpha(0.7D * strength));
        ElementLooks.flames(k, 1, floor, radius * 0.45D, 0.35D * (1.0D - k.progress()), strength, true);
        if (k.at(0)) {
            k.point(k.brush("minecraft:lava"), floor.add(0.0D, 0.1D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.fire.ambient", 0.25D, 1.2D);
        }
        if (k.every(4) && strength > 0.1D) {
            Vec3 lick = floor.add(k.gauss(radius * 0.35D), 0.05D, k.gauss(radius * 0.35D));
            k.point(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), lick, new Vec3(0.0D, 0.03D, 0.0D));
        }
        if (k.every(6) && strength > 0.1D) {
            k.point(k.brush("adapt:ash_fall", "minecraft:smoke"), floor.add(0.0D, 0.25D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    private static void seared(CueKit k) {
        double strength = k.envelope(3, 6);
        ElementLooks.flames(k, 0, k.anchor(), 0.35D, 0.45D * strength, strength, true);
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.burn", 0.5D, 1.1D);
        }
        if (k.every(3)) {
            k.point(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), k.at(k.gauss(0.2D), 0.6D, k.gauss(0.2D)),
                    new Vec3(0.0D, 0.04D, 0.0D));
        }
    }

    /**
     * Brimstone Dash. An ember streak runs in along the dash and stops at the creature, then a scorched ring opens on
     * the ground with a short ring of flame, embers thrown up and out and a few soul sparks.
     */
    static void brimstoneDash(CueKit k) {
        Vec3 direction = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 heading = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double radius = k.number("radius", 3.0D);
        Vec3 floor = k.ground();
        Vec3 chest = k.at(0.0D, 0.8D, 0.0D);
        if (k.age() < STREAK_TICKS) {
            double streak = 1.0D - k.age() / (double) STREAK_TICKS;
            Looks.tether(k, 0, chest.subtract(heading.multiply(2.5D)), chest, 0.08D, streak * k.firstPersonFade(chest),
                    SkillMaterial.NETHER_EMBER.packed());
        }
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        double fade = 1.0D - k.progress();
        ElementLooks.scorch(k, 1, floor, Math.max(0.3D, radius * run), 0.5D, fade);
        ElementLooks.flames(k, 2, floor, 0.6D + radius * 0.3D * run, 0.8D * fade, fade, false);
        if (k.at(0)) {
            k.cone(k.brush("adapt:ember", "minecraft:flame"), chest, Vec3.UP, 60.0D, k.count(12), 0.15D, 0.35D);
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), chest, k.count(5), 0.4D, 0.05D);
            k.scatter(k.brush("adapt:ash_fall", "minecraft:large_smoke"), chest, k.count(4), 0.5D, 0.02D);
            k.sound("minecraft:entity.blaze.shoot", 0.6D, 1.1D);
            k.sound("minecraft:entity.generic.explode", 0.35D, 1.6D);
        }
        if (k.during(2, BURST_TICKS - 2) && k.every(2)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), chest.add(k.gauss(radius * 0.3D), 0.4D, k.gauss(radius * 0.3D)),
                    new Vec3(0.0D, -0.05D, 0.0D));
        }
    }

    /**
     * Thermals. Ash and small flames rise from the heat below to the feet, and a ring of pale air opens under the feet
     * as the charges come back.
     */
    static void thermals(CueKit k) {
        int depth = Math.max(0, k.integer("depth", 2));
        Vec3 feet = k.anchor();
        Vec3 heat = feet.add(0.0D, -depth, 0.0D);
        double strength = k.envelope(3, 6);
        double ring = 0.4D + 0.5D * Shells.ease((k.age() + 1.0D) / 8.0D);
        Vec3 under = feet.add(0.0D, -0.15D, 0.0D);
        k.mesh(0, WorldMeshes.disc(GUST, under, Math.max(0.05D, ring - 0.12D), ring).segments(32)
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.6D * strength * k.firstPersonFade(under)));
        if (k.every(2)) {
            for (int mote = 0; mote < k.count(3); mote++) {
                Vec3 at = heat.add(k.gauss(0.3D), k.random().nextDouble() * depth, k.gauss(0.3D));
                k.point(k.brush("minecraft:white_ash"), at, new Vec3(0.0D, 0.08D, 0.0D));
            }
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), heat.add(k.gauss(0.2D), 0.3D, k.gauss(0.2D)),
                    new Vec3(0.0D, 0.06D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.wind_burst", 0.15D, 1.3D);
        }
    }
}
