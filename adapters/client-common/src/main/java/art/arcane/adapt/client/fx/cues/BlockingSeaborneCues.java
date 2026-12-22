package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Seaborne: a ward of water breaking off the shield, a Riptide spin through the attacker and a wave
 * that soaks everything it sweeps. Water carries the sea, slate and glass the shield.
 */
final class BlockingSeaborneCues {
    static final int BREAKWATER_TICKS = 10;
    static final int SPIN_TICKS = 8;
    static final int WAVE_TICKS = 14;
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final int FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int SPLASH_SLOT = 0;
    private static final int WARD_SLOT = 2;
    private static final int CORD_SLOT = 0;
    private static final int HIT_SLOT = 2;
    private static final int CREST_SLOT = 0;
    private static final int SOAK_SLOT = 4;
    private static final int DRIP_STEP = 4;

    private BlockingSeaborneCues() {
    }

    static void register(CueSet cues) {
        cues.cue("breakwater", BREAKWATER_TICKS, BlockingSeaborneCues::breakwater);
        cues.timed("spindrift_parry", SPIN_TICKS, BlockingSeaborneCues::spindriftParry);
        cues.timed("tidal_bash", WAVE_TICKS, BlockingSeaborneCues::tidalBash);
    }

    /**
     * Breakwater, on the blocking player. Water breaks off the shield face in a short splash, and a blue ring of the
     * ward spreads out round the chest and fades. A strike (flag {@code strike}) sounds a distant low thunder instead of
     * the splash; the bolt itself is Storm Strike's.
     */
    static void breakwater(CueKit k) {
        Vec3 facing = BlockingCues.unitLevel(k.vector("direction", null), NORTH);
        Vec3 rim = k.shieldPoint(false).add(facing.multiply(0.2D));
        double fade = k.envelope(2, 5);
        if (k.at(0)) {
            if (k.flag("strike")) {
                k.sound("minecraft:entity.lightning_bolt.thunder", 0.35D, 1.6D);
            } else {
                k.sound("minecraft:entity.player.splash", 0.4D, 1.3D);
            }
        }
        double run = Shells.ease((k.age() + 1.0D) / BREAKWATER_TICKS);
        ElementLooks.splash(k, SPLASH_SLOT, rim, 0.3D + 0.15D * run, 0.35D * (1.0D - run * 0.5D), fade * k.firstPersonFade(rim));
        ElementLooks.ring(k, WARD_SLOT, k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 0.5D, 1.1D, GLASS);
        if (k.flag("strike") && k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), k.at(0.0D, 1.0D, 0.0D), k.count(4), 0.5D, 0.08D);
        }
    }

    /**
     * Spindrift Parry. On the spinning player a cord of water trails back along the path and a thin spiral of splash
     * turns round the body, one riptide break at the start. A creature passed (flag {@code hit}) takes a foam ring at its
     * feet and a splash thrown to the side it is shoved, under one trident hit.
     */
    static void spindriftParry(CueKit k) {
        if (k.flag("hit")) {
            Vec3 aside = BlockingCues.unitLevel(k.vector("direction", null), NORTH);
            if (k.at(0)) {
                k.sound("minecraft:item.trident.hit", 0.7D, 1.0D);
                k.scatter(k.brush("minecraft:splash"), k.at(0.0D, 1.0D, 0.0D).add(aside.multiply(0.3D)), k.count(6), 0.3D, 0.12D);
            }
            ElementLooks.ring(k, HIT_SLOT, k.ground().add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.3D, 1.2D, FOAM);
            return;
        }
        Vec3 along = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 body = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_3", 0.8D, 1.1D);
        }
        double trail = Math.min(Math.max(1.0D, k.number("length", 6.0D)), 0.8D + k.age() * 0.9D);
        Looks.tether(k, CORD_SLOT, body.subtract(along.multiply(trail)), body.subtract(along.multiply(0.3D)), 0.05D,
                k.envelope(1, 4) * k.firstPersonFade(body), WATER);
        Vec3 side = CueKit.side(along);
        for (int strand = 0; strand < 2; strand++) {
            double turn = k.age() * 1.1D + strand * Math.PI;
            Vec3 offset = side.multiply(Math.cos(turn) * 0.45D).add(0.0D, Math.sin(turn) * 0.45D, 0.0D);
            k.point(k.brush("minecraft:splash"), body.add(offset).subtract(along.multiply(0.4D)), along.multiply(-0.04D));
        }
    }

    /**
     * Tidal Bash. A crest of water rolls out along the cone, a foam band riding on it, as far as {@code length}, under one
     * high splash. On a soaked creature (flag {@code soak}) beads of water drip off it for the whole soak and a small
     * ring spreads at its feet at the start.
     */
    static void tidalBash(CueKit k) {
        Vec3 dir = BlockingCues.unitLevel(k.vector("direction", null), NORTH);
        if (k.flag("soak")) {
            if (k.age() < 6) {
                ElementLooks.ring(k, SOAK_SLOT, k.ground().add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.2D, 0.8D, WATER);
            }
            if (k.every(DRIP_STEP)) {
                k.point(k.brush("minecraft:dripping_water"), k.at(k.gauss(0.25D), 1.4D, k.gauss(0.25D)), Vec3.ZERO);
            }
            return;
        }
        double length = Math.max(1.0D, k.number("length", 6.0D));
        double half = Math.atan(Math.max(0.1D, k.number("spread", 1.0D)));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:entity.player.splash.high_speed", 0.9D, 1.0D);
        }
        double run = Shells.ease((k.age() + 1.0D) / WAVE_TICKS);
        double front = length * run;
        double middle = TradeArt.angle(dir);
        double fade = k.envelope(3, 5);
        double own = k.firstPersonActor() ? 0.5D : 1.0D;
        double crest = 0.2D + 0.7D * Math.sin(Math.min(1.0D, run) * Math.PI);
        k.mesh(CREST_SLOT, WorldMeshes.arcBand(MeshArt.BAND, ground, front, 0.0D, crest, middle - half, middle + half)
                .segments(14).tint(WATER).alpha(0.6D * fade * own));
        k.mesh(CREST_SLOT + 1, WorldMeshes.arcBand(MeshArt.BAND, ground, Math.max(0.3D, front - 0.35D), 0.0D, crest * 0.5D,
                middle - half, middle + half).segments(14).tint(FOAM).alpha(0.5D * fade * own));
        if (k.every(2) && run < 1.0D) {
            Vec3 side = CueKit.side(dir);
            for (int i = -1; i <= 1; i++) {
                k.point(k.brush("minecraft:splash"), ground.add(dir.multiply(front)).add(side.multiply(i * front * Math.tan(half) * 0.6D))
                        .add(0.0D, 0.3D, 0.0D), new Vec3(0.0D, 0.05D, 0.0D));
            }
        }
    }
}
