package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

import static art.arcane.adapt.client.fx.cues.TimeThreads.HONEY;
import static art.arcane.adapt.client.fx.cues.TimeThreads.ICE;
import static art.arcane.adapt.client.fx.cues.TimeThreads.draw;

/** The coded cues of the pair abilities Chronos leads; holds and rewinds live in their own classes. */
final class ChronosPairCues {
    static final int STEEPED_BOMB_TICKS = 12;
    private static final int GLASS_CHIPS = 5;
    private static final double AIRTIME_DIAL = 0.45D;
    private static final int AIRTIME_GLINT_TICKS = 6;
    static final int SLOW_WAKE_TICKS = 20;

    private ChronosPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("borrowed_airtime", 1, ChronosPairCues::borrowedAirtime);
        cues.cue("borrowed_breath", 1, ChronosPairCues::borrowedBreath);
        cues.cue("last_second_parry", 1, ChronosPairCues::lastSecondParry);
        cues.cue("petrified_bark", 10, ChronosPairCues::petrifiedBark);
        cues.cue("punch_interest", 1, ChronosPairCues::punchInterest);
        cues.timed("slow_wake", SLOW_WAKE_TICKS, ChronosPairCues::slowWake);
        cues.cue("slow_wake_mark", 1, ChronosPairCues::slowWakeMark);
        cues.cue("steeped_bomb", STEEPED_BOMB_TICKS, ChronosPairCues::steepedBomb);
        ChronosPairHoldCues.register(cues);
        ChronosDigPairCues.register(cues);
        ChronosUndoPairCues.register(cues);
        ChronosAxesPairCues.register(cues);
        ChronosBlockingPairCues.register(cues);
        ChronosBuildPairCues.register(cues);
        ChronosBrewPairCues.register(cues);
        ChronosCraftPairCues.register(cues);
        ChronosEnchantPairCues.register(cues);
        ChronosDiscoveryPairCues.register(cues);
        ChronosGolemPairCues.register(cues);
    }

    /**
     * Borrowed Airtime: a spent charge comes back. The owner sees a small brass clock face flick open at their feet with
     * its hand sweeping backward; everyone sees a puff of cloud and a brass glint.
     */
    static void borrowedAirtime(CueKit k) {
        Vec3 feet = k.ground();
        if (k.followsSelf()) {
            ChronosArt.dial(k, feet, AIRTIME_DIAL, 0.0D);
            ChronosArt.sweep(k, ChronosArt.BLADE_BAND, feet.add(0.0D, 0.01D, 0.0D), AIRTIME_DIAL * 0.85D, 0.07D, 90.0D, 35.0D,
                    -0.3D);
        }
        Vec3 glint = feet.add(0.0D, 0.25D, 0.0D);
        k.flourish(AIRTIME_GLINT_TICKS, (int age) -> WorldMeshes.sprite(Shells.texture("star"), glint, 0.2D, 0.2D)
                .turn(age * 0.4D).tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(MeshArt.fade(age, AIRTIME_GLINT_TICKS)));
        k.scatter(k.brush("minecraft:cloud"), feet.add(0.0D, 0.15D, 0.0D), k.count(4), 0.15D, 0.02D);
        k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.2D);
        k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.4D);
    }

    /** A single breath breaks into two bubbles on the way up. */
    private static void borrowedBreath(CueKit k) {
        k.point(k.brush("minecraft:bubble"), k.at(0.07, 0.02, 0), new Vec3(0.01, 0.05, 0));
        k.point(k.brush("minecraft:bubble"), k.at(-0.05, -0.11, 0.03), new Vec3(-0.02, 0.03, 0));
        k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.3D);
    }

    /**
     * Slow Wake's freeze hit: a ring of cracked amethyst glass snaps round the struck point and holds while the mob is
     * stopped for the server's {@code ticks}, fissures split under its feet, and a puff of the runner's air carries on
     * past it. A harder hit, the {@code bonus} share, opens a wider ring.
     */
    static void slowWake(CueKit k) {
        Vec3 hit = k.anchor();
        Vec3 push = CueKit.flat(k.vector("direction", Vec3.ZERO));
        double height = k.number("height", 1.8D);
        double radius = 0.35D + 0.6D * Math.min(1.0D, k.number("bonus", 0.0D));
        double strength = k.envelope(2, 6);
        Vec3 axis = push.lengthSquared() > 1.0E-6D ? push : Vec3.UP;
        k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, hit, radius * 0.7D, radius).axis(axis).segments(24)
                .turn(k.age() * 0.02D).tint(SkillMaterial.CHRONOS_AMETHYST.packed()).alpha(0.8D * strength));
        Vec3 floor = k.groundAt(hit.add(0.0D, -height * 0.6D, 0.0D));
        MotionArt.crack(k, 1, floor == null ? k.ground() : floor, radius, 0, k.lifetime(),
                SkillMaterial.CHRONOS_AMETHYST.packed());
        if (k.at(0)) {
            CueKit.Brush air = k.brush("minecraft:cloud");
            for (int puff = 0; puff < k.count(3); puff++) {
                k.point(air, hit.add(k.gauss(0.1D), k.gauss(0.1D), k.gauss(0.1D)), push.multiply(0.12D));
            }
            k.sound("minecraft:block.amethyst_block.break", 0.7D, 1.6D);
        }
    }

    /**
     * A mob caught in Slow Wake: a faint brass clock hand turns round its feet and a ripple spreads from it now and
     * then; only the runner who marked it sees it.
     */
    static void slowWakeMark(CueKit k) {
        if (!k.isSelf("owner")) {
            return;
        }
        Vec3 feet = k.ground();
        ChronosArt.hands(k, feet, 0.35D, 1, -k.age() * 9.0D);
        if (k.every(10)) {
            MeshArt.ring(k, MeshArt.RIPPLE, feet, 0.3D, 0.03D, 0.06D, 8, SkillMaterial.CHRONOS_BRASS.packed());
        }
    }

    /** A short ricochet at the guard marks the riposte window. */
    static void lastSecondParry(CueKit k) {
        draw(k, k.anchor(), ICE, 0.6, 5, 0.079, -6,3,9, 0,0,0, 2,3,3, 9,6,5);
        k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
    }

    /** Petrified Bark: bark-brown and amethyst flakes turn once round the player as the layer hardens. */
    private static void petrifiedBark(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.7D, 0.6D);
            k.sound("minecraft:block.amethyst_block.hit", 0.5D, 0.8D);
        }
        int flakes = 2 + (int) Math.min(3.0D, k.number("points", 4.0D) / 4.0D);
        for (int flake = 0; flake < flakes; flake++) {
            double turn = k.age() * 0.7D + flake * 2.1D;
            Vec3 at = center.add(Math.cos(turn) * 0.7D, 0.5D - k.age() * 0.05D, Math.sin(turn) * 0.7D);
            k.point(flake == 1 ? k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.7F) : k.block(Id.minecraft("oak_wood")), at, Vec3.ZERO);
        }
    }

    /** A compact strike flicks back into the fist with a smaller second beat. */
    private static void punchInterest(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.46, 7, 0.064, 0,0,-7, -1,0,2, 2,2,-2, 2,2,-2, 5,3,4);
        k.sound("minecraft:block.sand.break", 0.6D, 1.3D);
    }

    /**
     * Steeped Bomb: the thrown bottle is caught at the field's rim and breaks there. Glass chips fall from the catch, two
     * short tongues of the potion splash on into the field along the bottle's way, and a few sand grains drop with them.
     */
    static void steepedBomb(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 way = CueKit.flat(k.heading());
        if (way.lengthSquared() < 1.0E-6D) {
            way = CueKit.flat(k.look());
        }
        way = way.normalize();
        int potion = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.6D, 1.0D);
            k.sound("minecraft:block.sand.step", 0.3D, 1.2D);
        }
        if (k.at(1)) {
            for (int grain = 0; grain < 3; grain++) {
                ChronosArt.grain(k, grain == 1 ? SkillMaterial.CHRONOS_BRASS : SkillMaterial.CHRONOS_SAND,
                        at.add(CueKit.side(way).multiply((grain - 1) * 0.08D)), way.multiply(0.02D));
            }
        }
        int chipAge = k.age();
        if (chipAge <= 10) {
            Vec3 ground = k.groundAt(at);
            TradeArt.Chips spec = TradeArt.Chips.thrown(GLASS_CHIPS, 0.12D).spread(70.0D)
                    .floor(ground == null ? at.y() - 3.0D : ground.y()).bounce(0.2D);
            List<TradeArt.Chip> chips = TradeArt.flight(spec, at, way.multiply(-1.0D), chipAge, 11);
            double alpha = chipAge < 5 ? 0.85D : 0.85D * (10.0D - chipAge) / 5.0D;
            for (int index = 0; index < chips.size(); index++) {
                TradeArt.Chip chip = chips.get(index);
                k.mesh(index, WorldMeshes.piece(chip.at(), FxPiece.SHARD, new Transform(Vec3.ZERO,
                        Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) chip.spin()), new Vec3(0.06D, 0.08D, 0.015D), Quat.IDENTITY))
                        .tint(SkillMaterial.BREWING_GLASS.packed()).alpha(Math.max(0.0D, alpha)));
            }
        }
        Vec3 left = CueKit.turn(way, 26.0D);
        Vec3 right = CueKit.turn(way, -26.0D);
        tongue(k, GLASS_CHIPS, potion, left, 0.7D, 0.3D, 0, 8);
        tongue(k, GLASS_CHIPS + 1, potion, right, 0.55D, 0.22D, 1, 7);
    }

    /** One short tongue of spilt potion leaving the anchor along {@code way}, arcing {@code rise} high over {@code reach}. */
    private static void tongue(CueKit k, int slot, int colour, Vec3 way, double reach, double rise, int start, int ticks) {
        double t = (k.age() - start + 0.5D) / ticks;
        if (t < 0.0D || t >= 1.0D) {
            return;
        }
        Vec3[] path = new Vec3[9];
        double[] widths = new double[path.length];
        for (int i = 0; i < path.length; i++) {
            double u = i / 8.0D;
            double time = t - Math.min(t, 0.37D) * (1.0D - u);
            path[i] = way.multiply(reach * time).add(0.0D, rise * 4.0D * time * (1.0D - time), 0.0D);
            widths[i] = 0.001D + 0.3D * u * u * (1.0D - u);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, widths).tint(colour)
                .alpha(0.79D * Math.min(1.0D, (1.0D - t) * 4.0D)));
    }
}
