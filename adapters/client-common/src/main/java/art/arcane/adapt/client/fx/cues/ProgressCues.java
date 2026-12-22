package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.api.fx.ProgressMagic.Spark;
import art.arcane.adapt.api.fx.ProgressMagic.Wake;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.Palette;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The client paints continuous ribbons through the same points used by the display rigs. An Adapt skill's rank, mastery
 * and Masterwork strokes are drawn in its {@link SkillMaterial} and their loose motes as the stroke's {@link Wake}; learn
 * and discover cues and other skills keep ivory stars.
 */
final class ProgressCues {
    private static final Id LINE = Shells.texture("line");
    private static final Id STAR = Shells.texture("star");
    private static final Id PETAL = Shells.texture("petal");
    private static final Id VEIL = Shells.texture("veil");
    private static final Id AFTERIMAGE = Shells.texture("afterimage");
    private static final Id STRAND = Shells.texture("strand");
    private static final Id WITHERBOUND = Id.adapt("nether/witherbound");
    private static final int SAMPLES = 2 * ProgressMagic.TRAIL_TICKS + 1;
    /** Widest a mote is drawn, so loose material stays near the size of a vanilla particle. */
    private static final double MOTE = 0.18;
    private static final double THREAD_REACH = 0.15;
    /** Witherbound's grey: every other spark and the ash flakes its stroke sheds. */
    static final int WITHER_ASH = 0x8A8580;
    private static final int ASH_EVERY = 3;
    private static final int ASH_MOST = 6;
    private static final int SEAL_SLOT = 100;

    /** Stroke colour, core and tip colour, the colour of every other spark, and whether the motes are the wake's material. */
    record Hues(int stroke, int core, int spark, boolean material) {
        Hues(int stroke, int core, boolean material) {
            this(stroke, core, stroke, material);
        }
    }

    private ProgressCues() {
    }

    static void register(CueSet cues) {
        cues.cue("level_up", ProgressMagic.LEVEL_UP.ticks(), k -> draw(k, ProgressMagic.LEVEL_UP));
        cues.cue("learn", ProgressMagic.LEARN.ticks(), k -> draw(k, ProgressMagic.LEARN));
        cues.cue("discover", ProgressMagic.DISCOVER.ticks(), k -> draw(k, ProgressMagic.DISCOVER));
        cues.cue("masterwork", ProgressMagic.MASTERWORK.ticks(), k -> draw(k, ProgressMagic.MASTERWORK));
    }

    static void draw(CueKit k, ProgressMagic magic) {
        // A masterwork is earned in a screen that hides the world round its actor; the screen heralds it for them instead.
        if (magic == ProgressMagic.MASTERWORK && k.firstPersonActor()) {
            return;
        }
        boolean rank = magic == ProgressMagic.LEVEL_UP;
        Id skill = rank ? k.id("lead", skill(k)) : skill(k);
        Id partner = rank ? k.id("partner", null) : null;
        Id mastery = rank ? k.id("mastery", null) : null;
        boolean wake = rank || magic == ProgressMagic.MASTERWORK;
        boolean wither = WITHERBOUND.equals(mastery);
        Hues own = wither ? new Hues(SkillMaterial.NETHER_CRUST.packed(), SkillMaterial.NETHER_SOUL.packed(), WITHER_ASH, true)
                : hues(skill, wake);
        Hues answer = partner == null ? new Hues(ProgressMagic.GOLD, ProgressMagic.IVORY, own.material()) : hues(partner, wake);
        Id brush = Shells.texture(magic.brush(skill).modelName());
        if (rank && own.material()) {
            seal(k, own);
        }
        int slot = 0;
        List<ProgressMagic.Flight> paths = mastery == null ? magic.flights(skill, k.integer("level", 1), partner)
                : ProgressMagic.mastery(skill, mastery);
        for (ProgressMagic.Flight flight : paths) {
            Id tip = flight.gold() && partner != null ? Shells.texture(magic.brush(partner).modelName()) : brush;
            Hues hues = flight.gold() ? answer : own;
            if (k.during(flight.start(), flight.end() + ProgressMagic.TRAIL_TICKS)) {
                Vec3[] points = new Vec3[SAMPLES];
                double[] widths = new double[SAMPLES];
                double[] fades = new double[SAMPLES];
                for (int i = 0; i < SAMPLES; i++) {
                    double lag = i * 0.5;
                    points[i] = flight.trailPoint(k.age(), lag);
                    widths[i] = flight.thickness(k.age(), lag);
                    fades[i] = 1 - lag / ProgressMagic.TRAIL_TICKS;
                }
                k.mesh(slot, WorldMeshes.ribbon(LINE, k.anchor(), points, widths).fades(fades).tint(hues.stroke()));
                for (int i = 0; i < SAMPLES; i++) {
                    widths[i] *= 0.22;
                }
                k.mesh(slot + 1, WorldMeshes.ribbon(LINE, k.anchor(), points, widths).fades(fades)
                        .tint(hues.core()).alpha(0.76));
            }
            slot += 2;
            for (int i = 0; i < ProgressMagic.SPARKS; i++) {
                Spark spark = flight.spark(i, k.age());
                if (spark.size() <= 0.001) {
                    continue;
                }
                int colour = i % 2 == 0 ? hues.core() : hues.spark();
                if (i == 0 || !hues.material()) {
                    k.mesh(slot + i, WorldMeshes.sprite(i == 0 ? tip : STAR, k.anchor().add(spark.at()), spark.size(), spark.size())
                            .turn(spark.turn()).tint(colour));
                } else {
                    mote(k, slot + i, flight.wake(), spark, flight.spark(i, k.age() - 1), colour);
                }
            }
            slot += ProgressMagic.SPARKS;
            int shed = k.age() - flight.start();
            if (wither && !flight.gold() && k.during(flight.start(), flight.end()) && shed % ASH_EVERY == 0 && shed / ASH_EVERY < ASH_MOST) {
                k.point(k.brush("adapt:ash_fall", "minecraft:ash").tint(Rgb.of(WITHER_ASH)), k.anchor().add(flight.point(k.age())),
                        new Vec3(0.0, -0.04, 0.0));
            }
            if (flight.wake() == Wake.STORM && k.at(flight.end())) {
                Vec3 end = k.anchor().add(flight.point(flight.end()));
                CueKit.Brush spark = k.brush("minecraft:electric_spark");
                k.point(spark, end, new Vec3(0.04, -0.06, 0.02));
                k.point(spark, end, new Vec3(-0.03, -0.08, -0.03));
            }
        }
    }

    /** The rank seal at the feet: a ring in the skill's material with a low rim in its lit core, see {@link ProgressMagic#SEAL_TICKS}. */
    static void seal(CueKit k, Hues hues) {
        double strength = ProgressMagic.sealStrength(k.age());
        if (strength <= 0.0) {
            return;
        }
        double radius = ProgressMagic.sealRadius(k.age());
        double half = ProgressMagic.SEAL_BAND * 0.5;
        Vec3 floor = k.ground().add(0.0, 0.03, 0.0);
        k.mesh(SEAL_SLOT, WorldMeshes.disc(MeshArt.BAND, floor, radius - half, radius + half).tint(hues.stroke()).alpha(0.85 * strength));
        k.mesh(SEAL_SLOT + 1, WorldMeshes.band(MeshArt.BAND, floor, radius + half, 0.0, ProgressMagic.SEAL_RIM * strength)
                .tint(hues.core()).alpha(0.55 * strength));
    }

    /** One loose mote shaped as the material the stroke moves; {@code before} is the same mote a tick earlier. */
    static void mote(CueKit k, int slot, Wake wake, Spark spark, Spark before, int colour) {
        Vec3 at = k.anchor().add(spark.at());
        double size = Math.min(MOTE, spark.size());
        double half = size * 0.5;
        float turn = (float) spark.turn();
        Quat tumble = Quat.axisAngle(0.6F, 0.8F, 0.0F, turn);
        WorldMeshes.Mesh mesh = switch (wake) {
            case EMBER, GLINT, STORM -> WorldMeshes.sprite(STAR, at, size, size).turn(turn);
            case CHIP -> WorldMeshes.box(at, pose(tumble, half, half * 0.6, half * 0.8));
            case THORN -> WorldMeshes.piece(at, FxPiece.SHARD, pose(tumble, half * 0.45, half * 1.2, half * 0.45));
            case DUST -> WorldMeshes.box(at, pose(tumble, half * 0.55, half * 0.55, half * 0.55));
            case ASH -> WorldMeshes.box(at, pose(tumble, half, half * 0.15, half * 0.7));
            case INK -> WorldMeshes.sphere(MeshArt.BAND, at, half * 0.6, 6, 0.0, 1.0).segments(8).alpha(0.9);
            case SPRAY -> WorldMeshes.sphere(MeshArt.BAND, at, half * 0.6, 6, 0.0, 1.0).segments(8).alpha(0.8);
            case LEAF -> WorldMeshes.card(PETAL, at, new double[]{0.001, half * 0.6, 0.001}, new double[]{half, 0.0, -half})
                    .axis(new Vec3(Math.sin(turn), 1.0, Math.cos(turn) * 0.5)).turn(turn);
            case VEIL -> WorldMeshes.sprite(VEIL, at, size, size).alpha(0.45);
            case ECHO -> WorldMeshes.sprite(AFTERIMAGE, at, size * 0.5, size).alpha(0.5);
            case THREAD -> {
                Vec3 back = before.at().subtract(spark.at());
                double length = back.length();
                Vec3 tail = length > THREAD_REACH ? back.multiply(THREAD_REACH / length) : back;
                Vec3 head = spark.at();
                Vec3 from = length < 1.0E-4 ? head.add(0.0, -0.02, 0.0) : head.add(tail);
                yield WorldMeshes.ribbon(STRAND, k.anchor(), new Vec3[]{from, head}, new double[]{0.004, half * 0.35});
            }
        };
        k.mesh(slot, mesh.tint(colour));
    }

    private static Transform pose(Quat rotation, double x, double y, double z) {
        return new Transform(Vec3.ZERO, rotation, new Vec3(x, y, z), Quat.IDENTITY);
    }

    /** An Adapt skill's material with a lit core when {@code wake}; otherwise the palette colour and the ivory core. */
    private static Hues hues(Id skill, boolean wake) {
        SkillMaterial material = wake ? SkillMaterial.find(skill).orElse(null) : null;
        if (material != null) {
            int body = material.primary().packed();
            return new Hues(body, ProgressMagic.lit(body), true);
        }
        Rgb tint = skill == null ? null : Palette.color(skill);
        return new Hues(tint == null ? ProgressMagic.GOLD : tint.packed(), ProgressMagic.IVORY, false);
    }

    private static Id skill(CueKit k) {
        Id skill = k.id("skill", null);
        Id adaptation = k.id("adaptation", null);
        if (skill == null && adaptation != null && adaptation.path().indexOf('/') > 0) {
            skill = Id.of(adaptation.namespace(), adaptation.path().substring(0, adaptation.path().indexOf('/')));
        }
        return skill == null ? k.skill() : skill;
    }
}
