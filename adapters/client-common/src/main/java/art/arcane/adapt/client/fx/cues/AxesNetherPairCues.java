package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Nether: Withering Bite, Soulfire Throw and Slag Burst. The axe draws the
 * swing and the split in steel and bark; Nether draws the result in crust, ember and soul blue.
 */
final class AxesNetherPairCues {
    private static final int CRUST = SkillMaterial.NETHER_CRUST.packed();
    private static final int EMBER = SkillMaterial.NETHER_EMBER.packed();
    private static final int SOUL = SkillMaterial.NETHER_SOUL.packed();
    private static final Vec3 SLAG_PIECE = new Vec3(0.18D, 0.12D, 0.18D);
    private static final int SLAG_PIECES = 5;
    private static final int MAX_EMBERS = 4;
    private static final double GRAVITY = 0.04D;

    private AxesNetherPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("withering_bite", 20, AxesNetherPairCues::witheringBite);
        cues.timed("soulfire_throw", 160, AxesNetherPairCues::soulfireThrow);
        cues.cue("slag_burst", 14, AxesNetherPairCues::slagBurst);
    }

    /**
     * Withering Bite. A dark rot band closes round the body at {@code height} and fades; on the swing itself (flag
     * {@code swing}) black ash flakes trail off the edge for 6 ticks and a soft wither skeleton hurt plays. Dark smoke
     * wisps rise off the body throughout.
     */
    static void witheringBite(CueKit k) {
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 feet = k.anchor();
        double close = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 5.0D));
        double y = height * 0.45D;
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, feet, 0.65D - 0.2D * close, y, y + 0.18D).segments(16).tint(CRUST)
                .alpha(0.55D * k.envelope(3, 8)));
        if (k.flag("swing") && k.during(0, 6)) {
            Vec3 edge = feet.add(0.0D, height * 0.6D, 0.0D);
            Vec3 trail = CueKit.flat(k.look()).multiply(-0.06D).add(0.0D, -0.01D, 0.0D);
            k.point(k.dust(SkillMaterial.NETHER_CRUST, 0.6F), edge.add(k.gauss(0.2D), k.gauss(0.15D), k.gauss(0.2D)), trail);
            k.point(k.brush("minecraft:white_ash"), edge.add(k.gauss(0.25D), 0.0D, k.gauss(0.25D)), trail);
        }
        if (k.every(4)) {
            k.point(k.brush("minecraft:smoke"), feet.add(k.gauss(0.2D), height * 0.8D, k.gauss(0.2D)), new Vec3(0.0D, 0.03D, 0.0D));
        }
        if (k.at(0) && k.flag("swing")) {
            k.sound("minecraft:entity.wither_skeleton.hurt", 0.35D, 0.8D);
        }
    }

    /**
     * Soulfire Throw. With flag {@code pulse} nothing, since the circle is already drawn here. Otherwise the circle, timed
     * by {@code ticks}: a soul blue rim of {@code radius} on the ground over a faint scorched floor, fading in over 4 ticks
     * and out over 8, with soul flames licking up inside and soul wisps rising. Soul escape on the first tick, low fire
     * crackle every 30.
     */
    static void soulfireThrow(CueKit k) {
        if (k.flag("pulse")) {
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.anchor();
        double bloom = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        double fade = k.envelope(4, 8);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground, (radius - 0.2D) * bloom, radius * bloom).segments(48).tint(SOUL)
                .alpha(0.75D * fade));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground.add(0.0D, 0.01D, 0.0D), 0.0D, radius * bloom).segments(48).tint(CRUST)
                .alpha(0.25D * fade));
        if (k.every(2) && fade > 0.2D) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            double reach = Math.sqrt(k.random().nextDouble()) * radius * bloom;
            Vec3 at = ground.add(Math.cos(angle) * reach, 0.1D, Math.sin(angle) * reach);
            k.point(k.brush("minecraft:soul_fire_flame"), at, new Vec3(0.0D, 0.02D, 0.0D));
        }
        if (k.every(6) && fade > 0.2D) {
            k.scatter(k.brush("minecraft:soul"), ground.add(0.0D, 0.3D, 0.0D), 1, radius * 0.5D, 0.01D);
        }
        if (k.at(0)) {
            k.sound("minecraft:particle.soul_escape", 0.9D, 0.8D);
        } else if (k.every(30)) {
            k.sound("minecraft:block.fire.ambient", 0.5D, 0.9D);
        }
    }

    /**
     * Slag Burst. The body cracks: slag pieces in ember cooling to crust burst out in a low dome of {@code radius} and
     * fall, a spit of lava and flame from the middle of {@code height}; on tick 3 an ember speck falls on each of the
     * {@code hits} creatures struck ({@code hit0} to {@code hit3}). Lava pop with a short extinguish hiss.
     */
    static void slagBurst(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 core = k.anchor();
        double floor = k.ground().y();
        double fade = k.age() < 9 ? 1.0D : Math.max(0.0D, (14.0D - k.age()) / 5.0D);
        double speed = Math.min(0.35D, radius * 0.06D);
        for (int index = 0; index < SLAG_PIECES; index++) {
            Vec3 out = CueKit.turn(new Vec3(0.0D, 0.0D, 1.0D), index * 360.0D / SLAG_PIECES + 20.0D);
            Vec3 velocity = out.multiply(speed).add(0.0D, 0.18D, 0.0D);
            Vec3 at = core.add(velocity.multiply(k.age())).add(0.0D, -0.5D * GRAVITY * k.age() * k.age(), 0.0D);
            if (at.y() < floor) {
                at = new Vec3(at.x(), floor, at.z());
            }
            int tint = AxesPairCues.mix(EMBER, CRUST, k.age() / 10.0D);
            Quat turn = Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) (k.age() * 0.4D + index));
            k.mesh(index, WorldMeshes.piece(at, FxPiece.FRAGMENT, new Transform(Vec3.ZERO, turn, SLAG_PIECE, Quat.IDENTITY))
                    .tint(tint).alpha(fade));
        }
        if (k.at(0)) {
            k.cone(k.brush("minecraft:lava"), core, Vec3.UP, 60.0D, 4, 0.1D, 0.25D);
            k.cone(k.brush("minecraft:flame"), core.add(0.0D, height * 0.1D, 0.0D), Vec3.UP, 70.0D, 6, 0.05D, 0.12D);
            k.sound("minecraft:block.lava.pop", 0.9D, 0.8D);
            k.sound("minecraft:block.fire.extinguish", 0.4D, 1.2D);
        }
        if (k.at(3)) {
            int hits = Math.max(0, Math.min(MAX_EMBERS, k.integer("hits", 0)));
            for (int index = 0; index < hits; index++) {
                Vec3 top = k.vector("hit" + index, null);
                if (top != null) {
                    k.point(k.brush("minecraft:small_flame"), top.add(0.0D, 0.3D, 0.0D), new Vec3(0.0D, -0.05D, 0.0D));
                }
            }
        }
    }
}
