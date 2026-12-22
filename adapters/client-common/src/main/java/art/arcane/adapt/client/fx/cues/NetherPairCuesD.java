package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Nether leading Blocking: Heat Sink's glowing rim and fire vent, Molten Wall's hot glass and Scorched Rim's flame lick. */
final class NetherPairCuesD {
    static final int VENT_TICKS = 14;
    static final int WALL_TICKS = 24;
    static final int FIZZLE_TICKS = 10;
    static final int BURST_TICKS = 16;
    static final int LICK_TICKS = 10;

    private NetherPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("heat_sink", VENT_TICKS, NetherPairCuesD::heatSink);
        cues.cue("molten_wall", WALL_TICKS, NetherPairCuesD::moltenWall);
        cues.cue("scorched_rim", LICK_TICKS, NetherPairCuesD::scorchedRim);
    }

    /**
     * Heat Sink. On a block, an ember ring glows on the shield's rim, brighter the fuller the store, and fades. On a vent,
     * soul fire licks off the rim, then flame tongues and ember streaks roar out across the cone and burn out.
     */
    static void heatSink(CueKit k) {
        if (!k.flag("vent")) {
            heatRim(k);
            return;
        }
        Vec3 direction = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 facing = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double range = Math.max(1.0D, Math.min(10.0D, k.number("range", 5.0D)));
        double arc = Math.max(10.0D, Math.min(150.0D, k.number("arc", 70.0D)));
        double heat = Math.max(0.2D, Math.min(1.0D, k.number("heat", 1.0D)));
        int hits = Math.max(0, k.integer("hits", 0));
        Vec3 mouth = BlockingCues.shieldPoint(k, facing);
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        double fade = k.envelope(1, 6);
        int tongues = 5;
        for (int tongue = 0; tongue < tongues; tongue++) {
            Vec3 ray = CueKit.turn(facing, -arc / 2.0D + arc * tongue / (tongues - 1.0D));
            Vec3 tip = mouth.add(ray.multiply(range * run));
            Looks.tether(k, tongue, mouth.add(ray.multiply(range * run * 0.35D)), tip, 0.08D + 0.05D * heat,
                    fade * k.firstPersonFade(tip), SkillMaterial.NETHER_EMBER.packed());
            Vec3 floor = k.groundAt(tip);
            if (floor != null) {
                ElementLooks.flames(k, 10 + tongue, floor, 0.3D, (0.4D + 0.4D * heat) * fade, fade, tongue == tongues / 2);
            }
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:ember", "minecraft:flame"), mouth, facing, arc / 2.0D, k.count(10 + 2 * Math.min(6, hits)), 0.3D,
                    0.6D);
            k.cone(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), mouth, facing, arc / 4.0D, k.count(5), 0.2D, 0.4D);
            k.sound("minecraft:entity.blaze.shoot", 0.9D, 0.9D);
            k.sound("minecraft:item.firecharge.use", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            k.scatter(k.brush("adapt:ash_fall", "minecraft:smoke"), mouth.add(facing.multiply(range * 0.5D)), k.count(5), 0.5D, 0.03D);
        }
    }

    private static void heatRim(CueKit k) {
        double heat = Math.max(0.1D, Math.min(1.0D, k.number("heat", 0.5D)));
        boolean main = k.flag("main");
        Vec3 facing = BlockingCues.guardFacing(k);
        Vec3 point = k.firstPersonActor() ? BlockingCues.handPoint(k) : main ? k.shieldPoint(true) : BlockingCues.shieldPoint(k, facing);
        double glow = k.envelope(3, 8) * (0.35D + 0.65D * heat);
        if (glow <= 0.0D) {
            return;
        }
        double scale = k.firstPersonActor() ? 0.6D : 1.0D;
        k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, point.add(facing.multiply(0.09D)), BlockingCues.RIM_INNER * scale,
                BlockingCues.RIM_OUTER * scale).axis(facing).segments(32).tint(SkillMaterial.NETHER_EMBER.packed()).alpha(glow));
        if (k.every(3) && heat > 0.5D) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER),
                    point.add(k.gauss(0.2D), 0.25D, k.gauss(0.2D)), new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /**
     * Molten Wall. While it stands: a hot ember band along the wall's foot with low flame tongues, taller where mobs press
     * it. A caught shot: a puff of smoke and a hiss where it hit. The burst: a scorched ring and a wall of flame racing
     * out from the wall's foot.
     */
    static void moltenWall(CueKit k) {
        if (k.flag("fizzle")) {
            fizzle(k);
            return;
        }
        if (k.flag("burst")) {
            burst(k);
            return;
        }
        if (k.age() >= WALL_TICKS) {
            return;
        }
        Vec3 along = CueKit.flat(k.vector("along", new Vec3(1.0D, 0.0D, 0.0D)));
        Vec3 axis = along.lengthSquared() > 1.0E-6D ? along.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        double width = Math.max(1.0D, Math.min(9.0D, k.number("width", 3.0D)));
        int pressed = Math.max(0, k.integer("pressed", 0));
        double strength = Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((WALL_TICKS - k.age()) / 6.0D));
        Vec3 foot = k.anchor();
        int cells = (int) Math.round(width);
        for (int cell = 0; cell < cells; cell++) {
            Vec3 at = foot.add(axis.multiply((cell + 0.5D) - width / 2.0D));
            ElementLooks.flames(k, cell, at.add(0.0D, 0.02D, 0.0D), 0.35D, (0.25D + 0.1D * Math.min(4, pressed)) * strength,
                    strength * 0.8D, false);
        }
        ElementLooks.scorch(k, 20, foot.add(0.0D, 0.02D, 0.0D), width * 0.55D, 0.5D, strength * 0.5D);
        if (k.every(6)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER),
                    foot.add(axis.multiply(k.gauss(width * 0.3D))).add(0.0D, 0.3D + 1.5D * k.random().nextDouble(), 0.0D),
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    private static void fizzle(CueKit k) {
        if (k.age() >= FIZZLE_TICKS) {
            return;
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:large_smoke"), k.anchor(), k.count(6), 0.2D, 0.04D);
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), k.count(4), 0.15D, 0.06D);
            k.sound("minecraft:block.fire.extinguish", 0.8D, 1.0D);
        }
        double fade = k.envelope(1, 6);
        ElementLooks.ring(k, 0, k.anchor(), Vec3.UP, 0.25D + 0.06D * k.age(), 0.08D, fade * 0.7D,
                SkillMaterial.NETHER_EMBER.packed());
    }

    private static void burst(CueKit k) {
        if (k.age() >= BURST_TICKS) {
            return;
        }
        double radius = Math.max(1.0D, Math.min(8.0D, k.number("radius", 4.0D)));
        int hits = Math.max(0, k.integer("hits", 0));
        Vec3 along = CueKit.flat(k.vector("along", new Vec3(1.0D, 0.0D, 0.0D)));
        Vec3 axis = along.lengthSquared() > 1.0E-6D ? along.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 floor = k.anchor().add(0.0D, 0.02D, 0.0D);
        double width = Math.max(1.0D, Math.min(9.0D, k.number("width", 3.0D)));
        double run = Shells.ease((k.age() + 1.0D) / 8.0D);
        double fade = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((BURST_TICKS - k.age()) / 8.0D));
        ElementLooks.scorch(k, 0, floor, radius * run, Math.min(1.2D, radius * 0.3D), fade);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 end = floor.add(axis.multiply(side * width * 0.5D));
            Looks.tether(k, 3 + (side + 1) / 2, floor, end, 0.12D, fade, SkillMaterial.NETHER_EMBER.packed());
        }
        ElementLooks.flames(k, 1, floor, radius * run, (0.6D + 0.1D * Math.min(5, hits)) * fade, fade, false);
        ElementLooks.flames(k, 2, floor, radius * run * 0.5D, 0.9D * fade, fade, true);
        if (k.at(0)) {
            k.ring(k.brush("adapt:ember", "minecraft:flame"), floor, 0.6D, k.count(16), 0.35D, 0.06D);
            k.sound("minecraft:item.firecharge.use", 0.9D, 0.8D);
            k.sound("minecraft:entity.blaze.shoot", 0.5D, 0.7D);
        }
        if (k.at(4)) {
            k.scatter(k.brush("adapt:ash_fall", "minecraft:smoke"), floor.add(0.0D, 0.6D, 0.0D), k.count(8), radius * 0.4D, 0.04D);
        }
    }

    /** Scorched Rim. Sparks spit off the shield rim toward the attacker and a short flame tongue licks out after them. */
    static void scorchedRim(CueKit k) {
        Vec3 toward = CueKit.flat(k.vector("toward", k.heading()));
        Vec3 facing = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        boolean main = k.flag("main");
        Vec3 point = k.firstPersonActor() ? BlockingCues.handPoint(k) : main ? k.shieldPoint(true) : BlockingCues.shieldPoint(k, facing);
        double fade = k.envelope(1, 6);
        double reach = 0.5D + 0.5D * Shells.ease((k.age() + 1.0D) / 4.0D);
        Vec3 tip = point.add(facing.multiply(reach));
        Looks.tether(k, 0, point.add(facing.multiply(0.1D)), tip, 0.07D, fade * k.firstPersonFade(tip),
                SkillMaterial.NETHER_EMBER.packed());
        k.mesh(1, WorldMeshes.disc(BlockingCues.EDGE_RING, point.add(facing.multiply(0.09D)), BlockingCues.RIM_INNER,
                BlockingCues.RIM_OUTER).axis(facing).segments(32).tint(SkillMaterial.NETHER_EMBER.packed()).alpha(0.8D * fade));
        if (k.at(0)) {
            k.cone(k.brush("guard_spark").tint(SkillMaterial.NETHER_EMBER), point, facing, 35.0D, k.count(6), 0.15D, 0.3D);
            k.sound("minecraft:block.fire.ambient", 0.6D, 1.3D);
        }
        if (k.at(2)) {
            k.cone(k.brush("adapt:ember", "minecraft:flame"), tip, facing, 20.0D, k.count(3), 0.05D, 0.1D);
        }
    }
}
