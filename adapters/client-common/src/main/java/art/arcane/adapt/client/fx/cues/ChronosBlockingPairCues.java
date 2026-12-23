package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** The coded cues of the pair abilities Chronos leads with Blocking. */
final class ChronosBlockingPairCues {
    static final int BANKED_BLOWS_TICKS = 10;
    static final int STANDING_SHADE_TICKS = 8;
    private static final int GLOW_TICKS = 6;
    private static final int RING_TICKS = 4;
    private static final double GLOW_BASE = 0.1D;
    private static final double GLOW_GROWTH = 0.12D;
    private static final double RING_START = 0.15D;
    private static final double RING_STEP = 0.12D;

    private ChronosBlockingPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("banked_blows", BANKED_BLOWS_TICKS, ChronosBlockingPairCues::bankedBlows);
        cues.cue("standing_shade", STANDING_SHADE_TICKS, ChronosBlockingPairCues::standingShade);
    }

    /**
     * Banked Blows: each stopped blow brightens the shield rim with amethyst flecks, brighter as the bank fills, with a
     * chime that climbs; a release throws a brass ring off the shield face. An axe disabling the shield only dims it.
     */
    static void bankedBlows(CueKit k) {
        Vec3 rim = shieldRim(k);
        Vec3 facing = CueKit.flat(k.look());
        Vec3 forward = facing.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : facing.normalize();
        double fill = Math.max(0.0D, Math.min(1.0D, k.number("fill", 0.0D)));
        boolean release = k.flag("release");
        if (k.flag("spent")) {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.hit", 0.4D, 0.6D);
            }
            return;
        }
        if (k.at(0)) {
            if (release) {
                k.sound("minecraft:item.mace.smash_ground", 0.35D, 1.4D);
                k.scatter(k.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), rim, 8, 0.3D, 0.03D);
            } else {
                k.sound("minecraft:item.shield.block", 0.5D, 1.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.8D + 0.8D * fill);
                k.scatter(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.6F), rim, 1 + (int) Math.round(3.0D * fill), 0.18D, 0.01D);
            }
        }
        if (release && k.during(0, RING_TICKS)) {
            double radius = RING_START + RING_STEP * k.age();
            if (k.firstPersonActor()) {
                // Particles this close to the player's own eye are never drawn, a mesh is.
                k.mesh(1, WorldMeshes.sprite(Shells.texture("edge_ring"), rim, 2.0D * radius, 2.0D * radius)
                        .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(1.0D - k.age() / (double) (RING_TICKS + 1)));
            } else {
                k.disc(k.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), rim.add(forward.multiply(0.15D)), forward, radius, 10, 0.02D, 0.0D);
            }
        }
        if (k.age() < GLOW_TICKS) {
            double alpha = Math.min(1.0D, k.age() + 1.0D) * Math.min(1.0D, (GLOW_TICKS - k.age()) / 3.0D);
            double size = GLOW_BASE + GLOW_GROWTH * fill;
            k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), rim, size, size)
                    .tint((release ? SkillMaterial.CHRONOS_BRASS : SkillMaterial.CHRONOS_AMETHYST).packed())
                    .alpha(alpha * (0.4D + 0.6D * fill)));
        }
    }

    /**
     * Standing Shade: a translucent amethyst copy of the weapon arm swings over the shield's edge toward the struck
     * enemy, and a few amethyst flecks fall from the arc.
     */
    static void standingShade(CueKit k) {
        Vec3 toward = k.args().vector("dir", k.look());
        Vec3 flat = CueKit.flat(toward);
        Vec3 forward = flat.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.normalize();
        Vec3 shoulder = k.anchor().add(0.0D, 1.55D, 0.0D).add(k.handSide(true).multiply(0.3D));
        Vec3 start = shoulder.add(0.0D, 0.5D, 0.0D).add(forward.multiply(0.1D));
        Vec3 end = shoulder.add(forward.multiply(1.6D)).add(0.0D, -0.1D, 0.0D);
        int tint = SkillMaterial.CHRONOS_AMETHYST.packed();
        if (k.at(0)) {
            MeshArt.streak(k, ChronosArt.BLADE_BAND, start, end, 0.07D, STANDING_SHADE_TICKS - 2, tint);
            k.sound("minecraft:entity.player.attack.weak", 0.5D, 0.8D);
            k.sound("minecraft:block.amethyst_block.hit", 0.25D, 1.2D);
        }
        if (k.age() < 4) {
            double share = (k.age() + 1.0D) / 4.0D;
            k.scatter(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.6F), start.add(end.subtract(start).multiply(share)), 1, 0.1D, 0.01D);
        }
    }

    /**
     * The rim of the shield in the hand flag {@code mainHand} names: low and outward from the shield face for everyone
     * else, and for the blocker in first person a point beside the raised shield, below and out from the view centre.
     */
    static Vec3 shieldRim(CueKit k) {
        Vec3 facing = CueKit.flat(k.look());
        Vec3 forward = facing.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : facing.normalize();
        Vec3 side = k.handSide(k.flag("mainHand"));
        if (k.firstPersonActor() && !k.flag("mainHand")) {
            return BlockingCues.innerRim(k);
        }
        if (k.firstPersonActor()) {
            return k.anchor().add(0.0D, 1.35D, 0.0D).add(forward.multiply(0.7D)).add(side.multiply(0.45D));
        }
        return k.anchor().add(0.0D, 1.05D, 0.0D).add(forward.multiply(0.45D)).add(side.multiply(0.35D));
    }
}
