package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.GravityListener;
import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.RestoreReason;
import art.arcane.adapt.api.motion.ShiftSpec;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.optics.crossing.GravityEase;
import art.arcane.optics.crossing.GravityFrame;
import art.arcane.optics.crossing.GravityRotations;
import art.arcane.optics.frame.AxisPermutation;
import art.arcane.optics.gravity.GravityChange;
import art.arcane.optics.gravity.GravityRuntime;
import art.arcane.optics.math.Face;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Gravity frames through the shaded Optics gravity runtime, under the source tag adapt:gravity_shift. */
public final class ModGravityPort implements GravityPort {
    static final String SOURCE = "adapt:gravity_shift";
    private static final Face[] DOWN_ORDER = {Face.D, Face.U, Face.N, Face.S, Face.E, Face.W};
    private static final Face[] FACING = {Face.S, Face.W, Face.N, Face.E};
    private static final Object LINK = new Object();
    private static volatile ModGravityPort live;
    private static volatile boolean linked;

    private final Map<UUID, Deque<Integer>> turns = new ConcurrentHashMap<>();
    private final List<GravityListener> listeners = new CopyOnWriteArrayList<>();

    public ModGravityPort() {
        live = this;
        synchronized (LINK) {
            if (!linked) {
                linked = true;
                GravityRuntime.listen(SOURCE, (Entity entity, GravityChange change) -> {
                    ModGravityPort port = live;
                    if (port != null && entity instanceof ServerPlayer player) {
                        port.changed(player, change);
                    }
                });
            }
        }
        FidelityChannels.receive(MotionFrame.GravityAct.class, (UUID player, MotionFrame.GravityAct act) -> {
            for (MotionFrame.KeyAct key : tap(act)) {
                FidelityChannels.dispatch(player, key);
            }
        });
    }

    /** A gravity act as the press and release of its binding, so the next press of the same key is an edge again. */
    static List<MotionFrame.KeyAct> tap(MotionFrame.GravityAct act) {
        return List.of(new MotionFrame.KeyAct(act.binding(), true, false),
            new MotionFrame.KeyAct(act.binding(), false, false));
    }

    @Override
    public boolean available() {
        return GravityRuntime.ownerEmbedder() != null;
    }

    @Override
    public Orientation of(PlayerRef player) {
        return orientation(GravityRuntime.frame(ModRefs.player(player)));
    }

    @Override
    public boolean turn(PlayerRef player, Turn turn, ShiftSpec spec) {
        ServerPlayer handle = ModRefs.player(player);
        Face forward = facing(handle.getYRot());
        return apply(player, handle, rotationTo(target(turn, forward), forward), spec);
    }

    @Override
    public boolean turnTo(PlayerRef player, BlockFace worldDown, ShiftSpec spec) {
        ServerPlayer handle = ModRefs.player(player);
        GravityFrame frame = GravityRuntime.frame(handle);
        Face local = frame.orientation().inverse().face(face(worldDown));
        if (local == Face.D) {
            return false;
        }
        return apply(player, handle, rotationTo(local, facing(handle.getYRot())), spec);
    }

    @Override
    public boolean stepBack(PlayerRef player, ShiftSpec spec) {
        ServerPlayer handle = ModRefs.player(player);
        Deque<Integer> stack = turns.get(player.uuid());
        if (stack == null || stack.isEmpty()) {
            if (!GravityRuntime.turnedBy(handle, SOURCE)) {
                return false;
            }
            return GravityRuntime.clear(handle, SOURCE, ease(spec), GravityRuntime.DEFAULT);
        }
        if (stack.size() == 1) {
            if (!GravityRuntime.clear(handle, SOURCE, ease(spec), GravityRuntime.DEFAULT)) {
                return false;
            }
            turns.remove(player.uuid());
            return true;
        }
        AxisPermutation last = GravityRotations.rotation(stack.peekLast());
        if (!GravityRuntime.turnLocal(handle, SOURCE, last.inverse(), ease(spec))) {
            return false;
        }
        stack.pollLast();
        return true;
    }

    @Override
    public int depth(PlayerRef player) {
        Deque<Integer> stack = turns.get(player.uuid());
        if (stack != null && !stack.isEmpty()) {
            return stack.size();
        }
        return GravityRuntime.turnedBy(ModRefs.player(player), SOURCE) ? 1 : 0;
    }

    @Override
    public void restore(PlayerRef player, RestoreReason reason) {
        ServerPlayer handle = ModRefs.player(player);
        turns.remove(player.uuid());
        if (GravityRuntime.turnedBy(handle, SOURCE)) {
            int ease = reason == RestoreReason.DEATH ? 0 : 8;
            GravityRuntime.clear(handle, SOURCE, ease, GravityRuntime.DEFAULT);
        }
    }

    @Override
    public Subscription onTurn(GravityListener listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    private boolean apply(PlayerRef player, ServerPlayer handle, AxisPermutation rotation, ShiftSpec spec) {
        GravityFrame frame = GravityRuntime.frame(handle);
        if (spec.faceReach() > 0.0D && !faceWithin(player, handle, frame.orientation().face(rotation.face(Face.D)), spec.faceReach())) {
            return false;
        }
        if (!GravityRuntime.turnLocal(handle, SOURCE, rotation, ease(spec))) {
            return false;
        }
        turns.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>()).addLast(GravityRotations.index(rotation));
        return true;
    }

    private static boolean faceWithin(PlayerRef player, ServerPlayer handle, Face down, double reach) {
        AABB box = handle.getBoundingBox();
        double half = switch (down.axisIndex()) {
            case 0 -> box.maxX - box.minX;
            case 1 -> box.maxY - box.minY;
            default -> box.maxZ - box.minZ;
        } / 2.0D;
        Vec3 center = new Vec3((box.minX + box.maxX) / 2.0D, (box.minY + box.maxY) / 2.0D, (box.minZ + box.maxZ) / 2.0D);
        Vec3 direction = new Vec3(down.x(), down.y(), down.z());
        BlockHit hit = player.world().rayTraceBlockHit(center, direction, half + reach, false);
        return hit != null;
    }

    private void changed(ServerPlayer player, GravityChange change) {
        if (change.kind() == GravityChange.Kind.CLEAR_ALL || change.kind() == GravityChange.Kind.RESTORE
            || change.kind() == GravityChange.Kind.CLEAR && SOURCE.equals(change.source())) {
            turns.remove(player.getUUID());
        }
        if (listeners.isEmpty() || change.from().equals(change.to())) {
            return;
        }
        PlayerRef ref = ModRefs.player(player);
        Orientation from = orientation(change.from());
        Orientation to = orientation(change.to());
        boolean byAdapt = SOURCE.equals(change.source());
        for (GravityListener listener : listeners) {
            listener.turned(ref, from, to, byAdapt);
        }
    }

    private static int ease(ShiftSpec spec) {
        return Math.max(0, Math.min(GravityEase.MAX_TICKS, spec.easeTicks()));
    }

    /** The local down a turn asks for, relative to the snapped facing. */
    static Face target(Turn turn, Face forward) {
        return switch (turn) {
            case FLIP -> Face.U;
            case AHEAD -> forward;
            case BEHIND -> forward.reverse();
            case LEFT -> left(forward);
            case RIGHT -> left(forward).reverse();
        };
    }

    /** Yaw snapped to the nearest horizontal face of the frame: 0 south, 90 west, 180 north, 270 east. */
    static Face facing(float yaw) {
        return FACING[Math.floorMod(Math.round(yaw / 90.0F), 4)];
    }

    /** Among the four rotations that put down on {@code localDown}, the smallest, keeping {@code forward} on a tie. */
    static AxisPermutation rotationTo(Face localDown, Face forward) {
        AxisPermutation best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int index = 0; index < GravityRotations.COUNT; index++) {
            AxisPermutation candidate = GravityRotations.rotation(index);
            if (candidate.face(Face.D) != localDown) {
                continue;
            }
            int score = trace(candidate) * 2 + (candidate.face(forward) == forward ? 1 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    static Orientation orientation(GravityFrame frame) {
        int index = GravityRotations.index(frame);
        return new Orientation(blockFace(DOWN_ORDER[index / 4]), index % 4);
    }

    static GravityFrame frame(Orientation orientation) {
        Face down = face(orientation.downFace());
        for (int slot = 0; slot < DOWN_ORDER.length; slot++) {
            if (DOWN_ORDER[slot] == down) {
                return GravityRotations.frame(slot * 4 + orientation.spin());
            }
        }
        throw new IllegalArgumentException("Not an axis direction: " + orientation.downFace());
    }

    private static int trace(AxisPermutation rotation) {
        int trace = 0;
        for (Face axis : new Face[]{Face.E, Face.U, Face.S}) {
            Face image = rotation.face(axis);
            trace += image == axis ? 1 : image == axis.reverse() ? -1 : 0;
        }
        return trace;
    }

    private static Face left(Face forward) {
        return switch (forward) {
            case S -> Face.E;
            case E -> Face.N;
            case N -> Face.W;
            case W -> Face.S;
            default -> throw new IllegalArgumentException("Facing must be horizontal: " + forward);
        };
    }

    static Face face(BlockFace face) {
        return switch (face) {
            case DOWN -> Face.D;
            case UP -> Face.U;
            case NORTH -> Face.N;
            case SOUTH -> Face.S;
            case EAST -> Face.E;
            case WEST -> Face.W;
            default -> throw new IllegalArgumentException("Not an axis direction: " + face);
        };
    }

    static BlockFace blockFace(Face face) {
        return switch (face) {
            case D -> BlockFace.DOWN;
            case U -> BlockFace.UP;
            case N -> BlockFace.NORTH;
            case S -> BlockFace.SOUTH;
            case E -> BlockFace.EAST;
            case W -> BlockFace.WEST;
        };
    }
}
