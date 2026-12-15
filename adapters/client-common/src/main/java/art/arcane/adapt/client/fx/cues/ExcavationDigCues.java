package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Excavation's digging states and their beats: haste, wet and dry digs, held gravel, shafts, burials and pet trails. */
final class ExcavationDigCues {
    /** Slowest level speed, in blocks per tick, at which a running pet still leaves a trail. */
    static final double REST = 0.03D;
    /** Longest a pet trails bones after it is sent, should the server never end the cue. */
    static final int TRAIL_TICKS = 400;
    static final int DRY_TICKS = 600;
    static final int HOLD_TICKS = 160;
    static final int SOFT_BEAT = 4;
    private static final double EYE = 1.55D;
    private static final Rgb SOIL = Rgb.of(0x86603F);
    private static final Rgb GILT = Rgb.of(0xE8C44A);
    private static final Rgb LAPIS = Rgb.of(0x4F7BE8);
    private static final Rgb SOUL = Rgb.of(0x8FE6EE);

    private ExcavationDigCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bone_trail", 1, ExcavationDigCues::boneTrail);
        cues.cue("buried_curse", 1, ExcavationDigCues::buriedCurse);
        cues.cue("dry_dig", DRY_TICKS, ExcavationDigCues::dryDig);
        cues.cue("enchant_clod", 10, ExcavationDigCues::enchantClod);
        cues.cue("haste_chips", 1, ExcavationDigCues::hasteChips);
        cues.cue("haste_onset", 12, ExcavationDigCues::hasteOnset);
        cues.cue("held_gravel", HOLD_TICKS + 1, ExcavationDigCues::heldGravel);
        cues.cue("mixed_face", SOFT_BEAT + 1, ExcavationDigCues::mixedFace);
        cues.cue("silt_cloud", 12, ExcavationDigCues::siltCloud);
        cues.cue("soul_shaft", 1, ExcavationDigCues::soulShaft);
        cues.cue("wet_dig", 1, ExcavationDigCues::wetDig);
        cues.cue("wet_onset", 10, ExcavationDigCues::wetOnset);
    }

    /** Strength of a one-shot state that lasts {@code ticks}: up over {@code in} ticks, held, down over the last {@code out}. */
    static double held(CueKit k, int ticks, int in, int out) {
        double rise = Math.min(1.0D, (k.age() + 1.0D) / Math.max(1, in));
        double fall = Math.min(1.0D, Math.max(0.0D, (double) (ticks - k.age()) / Math.max(1, out)));
        return Math.min(rise, fall);
    }

    /** The block face that looks most nearly along {@code toward}; the top face when it has no length. */
    static Vec3 face(Vec3 toward) {
        double x = Math.abs(toward.x());
        double y = Math.abs(toward.y());
        double z = Math.abs(toward.z());
        if (x < 1.0E-6D && y < 1.0E-6D && z < 1.0E-6D) {
            return Vec3.UP;
        }
        if (x >= y && x >= z) {
            return new Vec3(Math.signum(toward.x()), 0.0D, 0.0D);
        }
        return y >= z ? new Vec3(0.0D, Math.signum(toward.y()), 0.0D) : new Vec3(0.0D, 0.0D, Math.signum(toward.z()));
    }

    /** A pet sent at a grave kicks a scuff and a bone chip back off each stride; nothing while it stands. */
    static void boneTrail(CueKit k) {
        Vec3 run = CueKit.flat(k.motion());
        if (k.age() >= TRAIL_TICKS || run.lengthSquared() < REST * REST || !k.every(3)) {
            return;
        }
        Vec3 back = run.normalize().multiply(-1.0D);
        Vec3 heel = k.anchor().add(back.multiply(0.4D)).add(0.0D, 0.05D, 0.0D);
        k.point(k.brush("adapt:scuff", "minecraft:poof").tint(SOIL), heel, Vec3.ZERO);
        if (k.envelope(8, 0) >= 1.0D) {
            k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash"), heel.add(0.0D, 0.1D, 0.0D), back.add(0.0D, 0.9D, 0.0D),
                    30.0D, 1, 0.08D, 0.16D);
        }
    }

    /** Over a buried cursed item a thread of shade seeps out of the soil now and then, and the soil settles. */
    static void buriedCurse(CueKit k) {
        if (!k.every(40)) {
            return;
        }
        Vec3 soil = k.at(0.0D, -0.18D, 0.0D);
        k.point(k.brush("adapt:shade_seep", "minecraft:smoke"), soil.add(k.gauss(0.15D), 0.0D, k.gauss(0.15D)), new Vec3(0.0D, 0.02D, 0.0D));
        if (k.every(80)) {
            CueMotifs.wake(k, k.brush("adapt:dirt_clod", "minecraft:ash").tint(SOIL), soil, 0.3D, 4, -0.01D, 0.05D);
        }
    }

    /** A dug block under water stays dry: the water is pushed off it once, then bubbles bead on the pocket and rise. */
    static void dryDig(CueKit k) {
        int ticks = Math.max(1, Math.min(DRY_TICKS, k.integer("ticks", 200)));
        if (k.age() >= ticks) {
            return;
        }
        if (k.at(0)) {
            CueMotifs.scatter(k, k.brush("adapt:spring", "minecraft:splash"), k.anchor(), 0.45D, 10, 0.07D, false);
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 0.8D);
        }
        if (k.every(4)) {
            CueKit.Brush bubble = k.brush("adapt:bubble_stream", "minecraft:bubble");
            int beads = k.count(3, held(k, ticks, 10, 20));
            for (int bead = 0; bead < beads; bead++) {
                k.point(bubble, k.anchor().add(skin(k, 0.5D)), new Vec3(0.0D, 0.03D, 0.0D));
            }
        }
    }

    /** A random point on the faces of a cube reaching {@code half} from its centre. */
    private static Vec3 skin(CueKit k, double half) {
        double a = (k.random().nextDouble() * 2.0D - 1.0D) * half;
        double b = (k.random().nextDouble() * 2.0D - 1.0D) * half;
        double side = k.random().nextBoolean() ? half : -half;
        return switch (k.random().nextInt(3)) {
            case 0 -> new Vec3(side, a, b);
            case 1 -> new Vec3(a, side, b);
            default -> new Vec3(a, b, side);
        };
    }

    /** A clod splits on landing and reveals a lapis seam. */
    static void enchantClod(CueKit k) {
        double crack = Shells.ease((k.age() + 1) / 4.0);
        MeshArt.taper(k, 0, LAPIS.packed(), 0.06, Looks.strength(k, 1, 4), new Vec3(-0.19, 0.15, 0.21),
                new Vec3(0.05, 0.07, 0.16), new Vec3(0.13 * crack, 0.18, -0.03),
                new Vec3(0.44 * crack, 0.08, -0.26 * crack));
        if (k.at(1)) {
            k.cone(k.brush("adapt:insight_mote", "minecraft:enchant").tint(LAPIS), k.anchor(), Vec3.UP, 25.0D, 3, 0.03D, 0.06D);
        }
    }

    /** Hasted digging throws chips of the block's own soil off the face the shovel works. */
    static void hasteChips(CueKit k) {
        k.cone(k.brush("adapt:dirt_clod", "minecraft:ash").tint(k.color("tint", SOIL)), k.anchor(), k.vector("direction", Vec3.UP),
                50.0D, 3, 0.06D, 0.14D);
    }

    /** Haste takes hold: soil jumps in a ring round the feet and a gilt glint winds once up the body. */
    static void hasteOnset(CueKit k) {
        Vec3 feet = k.at(0.0D, -EYE, 0.0D);
        TradeArt.heaveRun(k, 0, feet, 0.3D, 0.9D, 0.15D, 0, 8, Id.minecraft("dirt"));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
        }
        if (!k.firstPersonActor()) {
            Looks.swirl(k, 2, feet, 0.5D, 0.3D + 1.5D * TradeArt.eased(k), k.age() * 0.1D, Looks.strength(k, 2.0D, 5.0D), GILT.packed());
        }
    }

    /** Held gravel: grit hangs still under the block for as long as it is held, then drops when it lets go. */
    static void heldGravel(CueKit k) {
        int ticks = Math.max(1, Math.min(HOLD_TICKS, k.integer("ticks", 40)));
        int blocks = Math.max(1, Math.min(8, k.integer("blocks", 1)));
        Vec3 under = k.at(0.0D, -0.5D, 0.0D);
        if (k.age() == ticks) {
            k.cone(k.brush("adapt:sand_grain", "minecraft:white_ash"), under, new Vec3(0.0D, -1.0D, 0.0D), 25.0D, 4 + blocks, 0.02D, 0.1D);
            return;
        }
        if (k.age() > ticks || !k.every(10)) {
            return;
        }
        CueKit.Brush grit = k.brush("adapt:held_grit", "minecraft:white_ash");
        int grains = k.count(2 + blocks, held(k, ticks, 6, 12));
        for (int grain = 0; grain < grains; grain++) {
            k.point(grit, under.add(k.gauss(0.3D), -0.05D - k.random().nextDouble() * 0.35D, k.gauss(0.3D)), Vec3.ZERO);
        }
    }

    /** Mixed Face opens on the face it clears: the pick strikes sparks and stone chips off it, then the shovel throws its soil. */
    static void mixedFace(CueKit k) {
        Vec3 normal = face(k.vector("direction", Vec3.ZERO));
        Vec3 on = k.anchor().add(normal.multiply(0.52D));
        boolean stone = k.integer("stone", 0) > 0;
        if (stone) {
            TradeArt.fracture(k, 0, on, normal, 0.25D + 0.2D * Shells.ease((k.age() + 1.0D) / 3.0D),
                    Shells.ease((SOFT_BEAT + 1.0D - k.age()) / 3.0D));
        }
        if (stone && k.at(0)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), on, normal, 40.0D, 3, 0.1D, 0.2D);
            k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), on, normal, 55.0D, 5, 0.08D, 0.18D);
        }
        if (k.integer("soft", 0) > 0 && k.at(stone ? SOFT_BEAT : 0)) {
            k.cone(k.brush("adapt:dirt_clod", "minecraft:ash").tint(SOIL), on, normal, 55.0D, 6, 0.05D, 0.12D);
        }
    }

    /** Silt is kicked off the bed: three murky rolls run out along it, each throwing a little mud. */
    static void siltCloud(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.mud.break", 0.5D, 0.6D);
        }
        TradeArt.heaveRun(k, 0, k.anchor(), 0.4D, 2.2D, 0.2D, 0, 11, Id.minecraft("mud"));
        if (k.at(2) || k.at(5)) {
            k.cone(k.brush("adapt:mud", "minecraft:squid_ink"), k.at(0.0D, 0.15D, 0.0D), Vec3.UP, 50.0D, 2, 0.03D, 0.1D);
        }
    }

    /** A soul burrow: wisps cling to the shaft's four walls and climb them, and one escapes over the lip. */
    static void soulShaft(CueKit k) {
        double height = Math.max(1.0D, Math.min(16.0D, k.number("height", 3.0D)));
        if (k.every(5)) {
            CueKit.Brush wisp = k.brush("adapt:soul_wisp", "minecraft:soul");
            int wisps = k.count(2, k.envelope(20, 0));
            for (int index = 0; index < wisps; index++) {
                double along = (k.random().nextDouble() * 2.0D - 1.0D) * 0.45D;
                double wall = k.random().nextBoolean() ? 0.45D : -0.45D;
                double y = k.random().nextDouble() * height;
                k.point(wisp, k.random().nextBoolean() ? k.at(wall, y, along) : k.at(along, y, wall), new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
        double drift = Math.sin(k.age() * 0.19);
        MeshArt.taper(k, 0, SOUL.packed(), 0.036, k.envelope(20, 0) * 0.63,
                new Vec3(0.39, height - 0.39, 0.31), new Vec3(0.47, height + 0.13, 0.23),
                new Vec3(0.58 + drift * 0.13, height + 0.26, 0.05), new Vec3(0.83, height + 0.1, -0.11));
    }

    /** A wet dig flicks water up off the block and mud out to its sides. */
    static void wetDig(CueKit k) {
        k.cone(k.brush("adapt:spring", "minecraft:splash"), k.anchor(), Vec3.UP, 40.0D, 3, 0.08D, 0.16D);
        CueMotifs.wake(k, k.brush("adapt:mud", "minecraft:squid_ink"), k.anchor(), 0.2D, 2, 0.05D, 0.08D);
    }

    /** Wet haste takes hold: water leaps in a ring round the feet and leaves a ring of glints on the ground. */
    static void wetOnset(CueKit k) {
        Vec3 ground = k.at(0.0D, 0.05D - EYE, 0.0D);
        Looks.wave(k, 0, ground, 0.2D, 0.9D, 0x6EB4E6);
        if (k.at(0)) {
            k.cone(k.brush("adapt:spring", "minecraft:splash"), ground, Vec3.UP, 40.0D, 4, 0.08D, 0.16D);
            k.sound("minecraft:entity.player.splash", 0.3D, 1.4D);
        }
    }
}
