package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Architect: Foundation Pour's chalk outline and filling slab, Lift Shaft's lining running down the
 * walls with its elevator ends marked, and Room Cut's face collapsing inward row by row.
 */
final class ExcavationBuildCues {
    static final int POUR_TICKS = 22;
    static final int LIFT_TICKS = 26;
    static final int ROOM_TICKS = 26;
    private static final int FADE_IN = 3;
    private static final int FADE_OUT = 6;
    private static final double EDGE = 0.06D;
    private static final double LIFT_RUN = 18.0D;

    private ExcavationBuildCues() {
    }

    static void register(CueSet cues) {
        cues.cue("foundation_pour", POUR_TICKS, ExcavationBuildCues::foundationPour);
        cues.cue("lift_shaft", LIFT_TICKS, ExcavationBuildCues::liftShaft);
        cues.cue("room_cut", ROOM_TICKS, ExcavationBuildCues::roomCut);
    }

    /** A flat strip of {@code length} along {@code along} from {@code start}, {@code width} across. */
    private static WorldMeshes.Mesh strip(Id texture, Vec3 start, Vec3 along, double length, double width, int tint,
                                          double alpha) {
        Vec3 axis = along.normalize();
        Vec3 across = Math.abs(axis.y()) > 0.95D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        double half = width * 0.5D;
        return WorldMeshes.card(texture, start, new double[]{half, half}, new double[]{length, 0.0D})
                .axis(axis).across(across).tint(tint).alpha(alpha);
    }

    /** The edges of a {@code width} by {@code length} rectangle centred on {@code center}, as four chalk strips from {@code slot}. */
    private static void outline(CueKit k, int slot, Vec3 center, double width, double length, double alpha) {
        int chalk = SkillMaterial.ARCHITECT_CHALK.packed();
        double hx = width * 0.5D;
        double hz = length * 0.5D;
        Vec3 west = center.add(-hx, 0.0D, -hz);
        Vec3 east = center.add(hx, 0.0D, -hz);
        k.mesh(slot, strip(MeshArt.BAND, west, new Vec3(1.0D, 0.0D, 0.0D), width, EDGE, chalk, alpha));
        k.mesh(slot + 1, strip(MeshArt.BAND, west.add(0.0D, 0.0D, length), new Vec3(1.0D, 0.0D, 0.0D), width, EDGE, chalk, alpha));
        k.mesh(slot + 2, strip(MeshArt.BAND, west, new Vec3(0.0D, 0.0D, 1.0D), length, EDGE, chalk, alpha));
        k.mesh(slot + 3, strip(MeshArt.BAND, east, new Vec3(0.0D, 0.0D, 1.0D), length, EDGE, chalk, alpha));
    }

    /**
     * Foundation Pour: a chalk outline settles onto the ground, the dug soil jumps out of the square, and the slab of
     * the poured block rises into it from below, with a low stone tick as each layer sets.
     */
    static void foundationPour(CueKit k) {
        Id block = k.id("block", Id.minecraft("stone"));
        double width = Math.max(1, Math.min(32, k.integer("width", 4)));
        double length = Math.max(1, Math.min(32, k.integer("length", 4)));
        int depth = Math.max(1, Math.min(8, k.integer("depth", 2)));
        Vec3 ground = k.anchor().add(0.0D, 0.03D, 0.0D);
        double alpha = 0.9D * ExcavationArt.pulse(k.age(), FADE_IN, 10, FADE_OUT + 3);
        if (alpha > 0.0D) {
            outline(k, 0, ground, width, length, alpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.8D);
        }
        if (k.age() < 8) {
            TradeArt.chipsOut(k, 10, ground, Vec3.UP, Id.minecraft("dirt"), TradeArt.Chips.thrown(6, 0.1D)
                    .size(0.05D, 0.1D), k.age(), 8);
        }
        double rise = Math.min(1.0D, Math.max(0.0D, (k.age() - 3.0D) / 9.0D));
        double slab = ExcavationArt.pulse(k.age() - 3, 4, 8, FADE_OUT);
        if (slab > 0.0D) {
            double top = ground.y() - (1.0D - rise) * depth;
            k.mesh(4, strip(TradeArt.blockTexture(block), new Vec3(ground.x(), top - 0.02D, ground.z() - length * 0.5D),
                    new Vec3(0.0D, 0.0D, 1.0D), length, width, 0xFFFFFF, 0.85D * slab));
        }
        for (int layer = 0; layer < depth; layer++) {
            if (k.at(6 + layer * 3)) {
                k.sound("minecraft:block.stone.place", 0.25D, 0.8D + layer * 0.1D);
            }
        }
    }

    /**
     * Lift Shaft: the lining runs down the four walls from the top with a cursor of chips, and a mote marks each
     * elevator end for about a second.
     */
    static void liftShaft(CueKit k) {
        Id block = k.id("block", Id.minecraft("stone"));
        Vec3 top = k.anchor();
        Vec3 bottom = k.vector("bottom", top.add(0.0D, -Math.max(1, k.integer("depth", 4)), 0.0D));
        double span = Math.max(1.0D, top.y() - bottom.y());
        double run = Math.min(1.0D, (k.age() + 1.0D) / LIFT_RUN);
        double reach = span * run;
        double alpha = 0.8D * ExcavationArt.pulse(k.age(), FADE_IN, LIFT_TICKS - FADE_IN - FADE_OUT, FADE_OUT);
        Id texture = TradeArt.blockTexture(block);
        Vec3[] walls = {new Vec3(0.5D, 0.0D, 0.0D), new Vec3(-0.5D, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, 0.5D), new Vec3(0.0D, 0.0D, -0.5D)};
        for (int wall = 0; wall < walls.length && alpha > 0.0D; wall++) {
            k.mesh(wall, strip(texture, top.add(walls[wall]).add(0.0D, 0.5D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), reach + 0.5D,
                    0.9D, 0xFFFFFF, alpha).turn(wall < 2 ? Math.PI * 0.5D : 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.5D, 0.9D);
        }
        if (run < 1.0D && k.every(2)) {
            Vec3 cursor = top.add(0.0D, -reach, 0.0D);
            for (Vec3 wall : walls) {
                k.point(k.block(block), cursor.add(wall.multiply(0.9D)), Vec3.ZERO);
            }
        }
        if (k.age() < 20 && k.every(4)) {
            CueKit.Brush mote = k.brush("minecraft:end_rod");
            k.point(mote, top.add(0.0D, 0.4D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
            k.point(mote, bottom.add(0.0D, 0.4D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    /**
     * Room Cut: the opening in the wall is edged in chalk, then the face collapses inward row by row, stone dust
     * rolling along the cut and chips of the wall thrown back out of it.
     */
    static void roomCut(CueKit k) {
        Id block = k.id("block", Id.minecraft("stone"));
        double width = Math.max(1, Math.min(32, k.integer("width", 7)));
        double height = Math.max(1, Math.min(16, k.integer("height", 4)));
        double depth = Math.max(1, Math.min(32, k.integer("depth", 7)));
        Vec3 into = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D)));
        into = into.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : into.normalize();
        Vec3 face = k.anchor().subtract(into.multiply(0.5D));
        Vec3 side = CueKit.side(into);
        double alpha = 0.9D * ExcavationArt.pulse(k.age(), FADE_IN, 10, FADE_OUT + 3);
        if (alpha > 0.0D) {
            int chalk = SkillMaterial.ARCHITECT_CHALK.packed();
            Vec3 corner = face.add(side.multiply(-width * 0.5D)).add(0.0D, -0.5D, 0.0D);
            k.mesh(0, strip(MeshArt.BAND, corner, side, width, EDGE, chalk, alpha));
            k.mesh(1, strip(MeshArt.BAND, corner.add(0.0D, height, 0.0D), side, width, EDGE, chalk, alpha));
            k.mesh(2, strip(MeshArt.BAND, corner, Vec3.UP, height, EDGE, chalk, alpha));
            k.mesh(3, strip(MeshArt.BAND, corner.add(side.multiply(width)), Vec3.UP, height, EDGE, chalk, alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.7D, 0.6D);
        }
        double run = Math.min(1.0D, (k.age() + 1.0D) / 16.0D);
        if (run < 1.0D && k.every(2)) {
            Vec3 row = face.add(into.multiply(depth * run)).add(0.0D, height * 0.5D - 0.5D, 0.0D);
            k.cone(k.brush("minecraft:poof"), row, into, 55.0D, 3, 0.02D, 0.05D);
        }
        if (k.age() < 10) {
            TradeArt.chipsOut(k, 10, face.add(0.0D, height * 0.4D, 0.0D), into.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), block,
                    TradeArt.Chips.thrown(5, 0.12D).size(0.05D, 0.1D), k.age(), 10);
        }
    }
}
