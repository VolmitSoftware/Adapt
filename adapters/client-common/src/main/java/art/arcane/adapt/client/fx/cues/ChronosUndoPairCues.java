package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

import static art.arcane.adapt.client.fx.cues.TimeThreads.draw;

/** Chronos pair cues that run something backward: replayed paths, recalled mobs and gear put back the way it was. */
final class ChronosUndoPairCues {
    static final int ECHOED_DEATHS_TICKS = 14;
    static final double POOL_CAP = 1.2D;
    static final int RETAKE_TICKS = 10;
    private static final Id RETAKE_FIGURE = Shells.texture("chrono_ghost");

    private ChronosUndoPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("back_to_the_wound", 5, ChronosUndoPairCues::backToTheWound);
        cues.cue("echoed_deaths", ECHOED_DEATHS_TICKS, ChronosUndoPairCues::echoedDeaths);
        cues.cue("recall_grip", 4, ChronosUndoPairCues::recallGrip);
        cues.cue("retake", RETAKE_TICKS, ChronosUndoPairCues::retake);
        cues.cue("retake_edge", 1, ChronosUndoPairCues::retakeEdge);
    }

    /** A loose stitch tightens across the old wound when the mob arrives. */
    private static void backToTheWound(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 wound = from.add(ChronosArt.path(k));
        if (k.at(0)) {
            ChronosArt.rewindTrail(k, wound, from, 3, 0.06D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
        }
        if (k.at(4)) {
            draw(k, wound, 0xE79985, 0.5, 8, 0.055, -8,3,2, -3,0,4, -5,-2,3, 4,1,4, 2,-2,3, 6,0,0);
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.8D);
        }
    }

    /**
     * Echoed Deaths: the replayed corpse bursts in Trag'Oul blood and bone sized to its blast, bone fragments landing
     * round it and a pool spreading and shrinking where it fell, while sand still runs out of the moment.
     */
    static void echoedDeaths(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        int bone = SkillMaterial.TRAGOUL_IVORY.packed();
        if (k.at(0)) {
            ChronosArt.sandFall(k, k.at(0, 0.45, 0), 3, 0.13);
            k.sound("minecraft:block.bone_block.break", 0.6D, 0.65D);
            k.sound("minecraft:entity.generic.explode", 0.4D, 1.0D);
        }
        TragOulCues.splinters(k, 0, radius, blood, bone);
        double floor = k.ground().y();
        double speed = Math.max(0.04D, Math.min(0.2D, radius * 0.35D / 8.0D));
        if (k.age() <= 8) {
            TradeArt.Chips fragments = TradeArt.Chips.thrown(4, speed).rise(0.15D).floor(floor).bounce(0.3D);
            List<TradeArt.Chip> pieces = TradeArt.flight(fragments, k.anchor(), null, k.age(), 9);
            double alpha = k.age() < 3 ? 1.0D : (8.0D - k.age()) / 6.0D;
            for (int index = 0; index < pieces.size(); index++) {
                TradeArt.Chip piece = pieces.get(index);
                k.mesh(2 + index, WorldMeshes.piece(piece.at(), FxPiece.FRAGMENT, new Transform(Vec3.ZERO,
                        Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) piece.spin()), new Vec3(0.1D, 0.1D, 0.1D), Quat.IDENTITY))
                        .tint(bone).alpha(Math.max(0.0D, alpha)));
            }
        }
        if (k.age() <= 6) {
            TradeArt.Chips drops = TradeArt.Chips.thrown(4, speed * 1.2D).rise(0.2D).floor(floor);
            List<TradeArt.Chip> flying = TradeArt.flight(drops, k.anchor().add(0.0D, 0.1D, 0.0D), null, k.age(), 7);
            for (int index = 0; index < flying.size(); index++) {
                k.mesh(6 + index, WorldMeshes.sphere(MeshArt.BAND, flying.get(index).at(), 0.05D).tint(blood));
            }
        }
        if (k.during(4, ECHOED_DEATHS_TICKS - 1)) {
            double size = poolRadius(radius) * (ECHOED_DEATHS_TICKS - k.age()) / 10.0D;
            if (size > 1.0E-3D) {
                k.mesh(10, WorldMeshes.disc(MeshArt.BAND, k.ground(), 0.0D, size).segments(24).tint(blood));
            }
        }
    }

    /** The widest the blood pool of a blast of {@code radius} spreads. */
    static double poolRadius(double radius) {
        return Math.min(POOL_CAP, radius * 0.3D);
    }

    /** Recall Grip: a streak runs along the way the mob is pulled and sand falls where it arrives. */
    private static void recallGrip(CueKit k) {
        Vec3 path = ChronosArt.path(k);
        Vec3 end = k.anchor().add(path);
        if (k.at(0)) {
            ChronosArt.streak(k, k.anchor(), end);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(3)) {
            k.scatter(k.brush(ChronosArt.SAND), end, 6, 0.2D, 0.03D);
        }
    }

    /**
     * Retake: the way back is drawn in brass from where the runner fell, through the path they flew, to the edge; cloud
     * and amethyst dust swirl in on the edge and the waiting image fades as the runner lands in it.
     */
    static void retake(CueKit k) {
        Vec3 edge = k.anchor();
        if (k.at(0)) {
            Vec3 from = edge.add(k.vector("from", Vec3.ZERO));
            Vec3 middle = edge.add(k.vector("middle", Vec3.ZERO));
            Vec3 near = edge.add(k.vector("near", Vec3.ZERO));
            Vec3 body = new Vec3(0.0D, 0.9D, 0.0D);
            ChronosArt.streak(k, from.add(body), middle.add(body));
            ChronosArt.streak(k, middle.add(body), near.add(body));
            ChronosArt.streak(k, near.add(body), edge.add(body));
            k.sound("minecraft:block.amethyst_cluster.break", 0.35D, 1.1D);
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.7D);
        }
        double fade = 1.0D - k.progress();
        k.mesh(0, WorldMeshes.sprite(RETAKE_FIGURE, edge.add(0.0D, 0.95D, 0.0D), 0.5D, 1.9D).upright()
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.45D * fade));
        if (k.every(2)) {
            double turn = k.age() * 40.0D;
            Vec3 center = edge.add(0.0D, 0.9D, 0.0D);
            for (int spoke = 0; spoke < 3; spoke++) {
                Vec3 out = ChronosArt.spoke(turn + spoke * 120.0D).multiply(0.6D * fade + 0.1D);
                k.point(k.brush("minecraft:cloud"), center.add(out), out.multiply(-0.15D));
                k.point(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.7F), center.add(out).add(0.0D, -0.3D, 0.0D),
                        out.multiply(-0.2D));
            }
        }
    }

    /**
     * Retake's waiting image: while the runner is in the air, a pale afterimage of them stands on the edge they left,
     * so everyone can see where they may come back.
     */
    static void retakeEdge(CueKit k) {
        Vec3 edge = k.vector("edge", k.anchor());
        double strength = k.envelope(4, 0);
        k.mesh(0, WorldMeshes.sprite(RETAKE_FIGURE, edge.add(0.0D, 0.95D, 0.0D), 0.5D, 1.9D).upright()
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.35D * strength));
    }
}
