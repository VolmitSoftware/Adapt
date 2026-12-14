package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AREA marks as drawn volumes ({@link AreaGeometry}). Each area eases in when it appears and out when its mark ends;
 * one that moves or resizes under the same key glides to its new box. The ground under each area is read from the
 * level a few times a second, not every frame.
 */
public final class AreaVolumes {
    static final int EASE_IN_TICKS = 6;
    static final int EASE_OUT_TICKS = 8;
    static final int GLIDE_TICKS = 3;
    private static final int GROUND_TICKS = 10;
    private static final double FLUID_TOP = 0.9D;
    private static final double SEPARATION = 0.006D;
    private static final Map<String, Shown> SHOWN = new HashMap<>();
    private static ClientLevel level;

    private AreaVolumes() {
    }

    private static final class Shown {
        private AreaGeometry.Box from;
        private AreaGeometry.Box box;
        private int age;
        private int glide = GLIDE_TICKS;
        private int leaving = -1;
        private int groundAge = GROUND_TICKS;
        private AreaGeometry.Footprint ground = AreaGeometry.Footprint.none();

        private Shown(AreaGeometry.Box box) {
            this.from = box;
            this.box = box;
        }
    }

    /** The box one AREA mark asks for, or null for any other mark or one with no volume. */
    static AreaGeometry.Box box(FxFrame.Mark frame) {
        if (frame.kind() != FxFrame.Mark.Kind.AREA || frame.a() == null || frame.b() == null || frame.b().x() <= 0.0D
                || frame.b().y() <= 0.0D || frame.b().z() <= 0.0D) {
            return null;
        }
        int rgb = frame.color() == FxFrame.NO_COLOR ? 0xFFFFFF : frame.color() & 0xFFFFFF;
        return new AreaGeometry.Box(frame.a().x(), frame.a().y(), frame.a().z(), frame.b().x(), frame.b().y(), frame.b().z(),
                rgb, frame.alpha() >= 1.0F);
    }

    /** Matches the drawn areas to the visible marks, once a client tick. */
    public static void tick(List<ClientMark> marks) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            SHOWN.clear();
            level = current;
        }
        if (current == null) {
            return;
        }
        Set<String> wanted = new HashSet<>();
        for (ClientMark mark : marks) {
            AreaGeometry.Box box = box(mark.frame());
            if (box == null) {
                continue;
            }
            String key = mark.frame().channel() + '|' + mark.frame().key();
            wanted.add(key);
            Shown shown = SHOWN.get(key);
            if (shown == null) {
                SHOWN.put(key, new Shown(box));
                continue;
            }
            shown.leaving = -1;
            if (!shown.box.equals(box)) {
                shown.from = current(shown, 0.0F);
                shown.box = box;
                shown.glide = 0;
                shown.groundAge = GROUND_TICKS;
            }
        }
        Iterator<Map.Entry<String, Shown>> entries = SHOWN.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<String, Shown> entry = entries.next();
            Shown shown = entry.getValue();
            if (!wanted.contains(entry.getKey()) && shown.leaving < 0) {
                shown.leaving = 0;
            }
            if (shown.leaving >= 0 && ++shown.leaving > EASE_OUT_TICKS) {
                entries.remove();
                continue;
            }
            shown.age++;
            if (shown.glide < GLIDE_TICKS) {
                shown.glide++;
            }
            if (++shown.groundAge >= GROUND_TICKS) {
                shown.groundAge = 0;
                shown.ground = ground(current, shown.box);
            }
        }
    }

    /** Drops every area, as when the client leaves a server or changes world. */
    public static void reset() {
        SHOWN.clear();
    }

    /**
     * Adds this frame's area quads to {@code batches} and their lines to {@code lines}. The area in focus (the edited
     * one, else the smallest around the camera, else the nearest) is drawn in full; the others show only their
     * perimeter line and corners, each lifted a hair above the last so lines that meet do not fight.
     */
    static void frame(List<WorldMeshes.Batch> batches, List<double[]> lines, double cameraX, double cameraY, double cameraZ,
                      float partialTick) {
        if (SHOWN.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>(SHOWN.keySet());
        keys.sort(null);
        String focus = focus(keys, cameraX, cameraY, cameraZ);
        AreaGeometry.Quads quads = new AreaGeometry.Quads();
        double seconds = System.currentTimeMillis() / 1000.0D;
        int rank = 0;
        for (String key : keys) {
            Shown shown = SHOWN.get(key);
            double strength = strength(shown, partialTick);
            if (strength <= 0.004D) {
                continue;
            }
            AreaGeometry.Box box = current(shown, partialTick);
            int rgb = box.rgb();
            if (!key.equals(focus)) {
                List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(box, shown.ground, AreaGeometry.LIFT + SEPARATION * ++rank);
                AreaGeometry.footprint(lines, pieces, rgb, strength, false);
                AreaGeometry.corners(lines, pieces, rgb, strength, false);
                continue;
            }
            List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(box, shown.ground, AreaGeometry.LIFT);
            AreaGeometry.inlay(quads, pieces, rgb, strength);
            AreaGeometry.curtain(quads, pieces, box, rgb, strength);
            AreaGeometry.edgeGlow(quads, pieces, box, rgb, strength);
            AreaGeometry.valance(quads, pieces, box, rgb, strength);
            AreaGeometry.footprint(lines, pieces, rgb, strength, true);
            AreaGeometry.ticks(lines, pieces, rgb, strength);
            AreaGeometry.corners(lines, pieces, rgb, strength, true);
            AreaGeometry.verticals(lines, pieces, box, rgb, strength);
            AreaGeometry.roof(lines, box, rgb, strength);
            AreaGeometry.sweep(lines, pieces, rgb, strength, seconds);
            AreaGeometry.scan(quads, lines, pieces, box, rgb, strength, seconds);
        }
        WorldMeshes.Batch batch = quads.batch(LineRibbons.TEXTURE);
        if (batch != null) {
            batches.add(batch);
        }
    }

    private static String focus(List<String> keys, double cameraX, double cameraY, double cameraZ) {
        String best = null;
        double bestScore = Double.MAX_VALUE;
        for (String key : keys) {
            AreaGeometry.Box box = SHOWN.get(key).box;
            double score = focusScore(box, cameraX, cameraY, cameraZ);
            if (score < bestScore) {
                bestScore = score;
                best = key;
            }
        }
        return best;
    }

    /** Lower is more in focus: an edited area first, then an area around the camera by volume, then one outside by distance. */
    static double focusScore(AreaGeometry.Box box, double cameraX, double cameraY, double cameraZ) {
        if (box.edited()) {
            return -Double.MAX_VALUE;
        }
        if (AreaGeometry.inside(box, cameraX, cameraY, cameraZ)) {
            return -1.0E9D + box.sizeX() * box.sizeY() * box.sizeZ();
        }
        double dx = Math.max(0.0D, Math.max(box.x() - cameraX, cameraX - box.maxX()));
        double dy = Math.max(0.0D, Math.max(box.y() - cameraY, cameraY - box.maxY()));
        double dz = Math.max(0.0D, Math.max(box.z() - cameraZ, cameraZ - box.maxZ()));
        return dx * dx + dy * dy + dz * dz;
    }

    private static AreaGeometry.Box current(Shown shown, float partialTick) {
        if (shown.glide >= GLIDE_TICKS) {
            return shown.box;
        }
        double share = (shown.glide + partialTick) / GLIDE_TICKS;
        return shown.from.toward(shown.box, share * share * (3.0D - 2.0D * share));
    }

    /** How far up an area is, 0 to 1, eased in from when it appeared and out from when its mark ended. */
    static double strength(int age, int leaving, float partialTick) {
        double in = Math.min(1.0D, (age + partialTick) / EASE_IN_TICKS);
        double out = leaving < 0 ? 1.0D : 1.0D - Math.min(1.0D, (leaving + partialTick) / EASE_OUT_TICKS);
        double linear = Math.max(0.0D, Math.min(in, out));
        return linear * linear * (3.0D - 2.0D * linear);
    }

    private static double strength(Shown shown, float partialTick) {
        return strength(shown.age, shown.leaving, partialTick);
    }

    /** For each column of the box, the top of the highest ground inside it: a block with a collision shape, or a fluid. */
    private static AreaGeometry.Footprint ground(ClientLevel current, AreaGeometry.Box box) {
        int minX = (int) Math.floor(box.x());
        int minZ = (int) Math.floor(box.z());
        int sizeX = (int) Math.ceil(box.maxX()) - minX;
        int sizeZ = (int) Math.ceil(box.maxZ()) - minZ;
        int bottom = (int) Math.floor(box.y());
        int top = (int) Math.ceil(box.maxY()) - 1;
        double[] surface = new double[Math.max(0, sizeX * sizeZ)];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int column = 0; column < sizeX; column++) {
            for (int row = 0; row < sizeZ; row++) {
                surface[column * sizeZ + row] = Double.NaN;
                int x = minX + column;
                int z = minZ + row;
                if (!current.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = top; y >= bottom; y--) {
                    at.set(x, y, z);
                    double height = height(current, at);
                    if (!Double.isNaN(height)) {
                        double ground = y + height;
                        surface[column * sizeZ + row] = ground >= box.maxY() - 1.0E-3D ? Double.NaN : ground;
                        break;
                    }
                }
            }
        }
        return new AreaGeometry.Footprint(minX, minZ, sizeX, sizeZ, surface);
    }

    /** How high in its block the ground at {@code at} stands, or NaN where there is none to stand on. */
    private static double height(ClientLevel current, BlockPos at) {
        BlockState state = current.getBlockState(at);
        if (state.isAir()) {
            return Double.NaN;
        }
        VoxelShape shape = state.getCollisionShape(current, at);
        if (!shape.isEmpty()) {
            return shape.max(Direction.Axis.Y);
        }
        return state.getFluidState().isEmpty() ? Double.NaN : FLUID_TOP;
    }
}
