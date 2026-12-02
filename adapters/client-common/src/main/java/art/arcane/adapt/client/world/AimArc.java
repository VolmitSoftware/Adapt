package art.arcane.adapt.client.world;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The local player's aim arc: a thin faint white line along the predicted flight, traced every frame from the current
 * eye and look, fading toward its end and stopping at the first block or creature it meets. A cue keeps it shown.
 */
public final class AimArc {
    public static final int STEPS = 60;
    public static final double START = 1.8D;
    public static final double REACH = 40.0D;
    static final long HOLD_NANOS = 150_000_000L;
    static final int COLOR = 0xFFFFFF;
    static final double NEAR_ALPHA = 110.0D;
    static final double FAR_ALPHA = 25.0D;
    static final float WIDTH = 1.5F;

    private static volatile double speed;
    private static volatile double drag;
    private static volatile double gravity;
    private static volatile long shownUntil;

    private AimArc() {
    }

    /** Keeps the arc drawn for a moment longer with this flight; called each tick by the aim cue. */
    public static void show(double launchSpeed, double dragFactor, double gravityStep) {
        speed = launchSpeed;
        drag = dragFactor;
        gravity = gravityStep;
        shownUntil = System.nanoTime() + HOLD_NANOS;
    }

    static void add(List<double[]> lines, float partialTick) {
        if (System.nanoTime() > shownUntil) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 position = new Vec3(eye.x, eye.y - 0.1D, eye.z);
        Vec3 velocity = player.getViewVector(partialTick).scale(speed);
        double travelled = 0.0D;
        Vec3 drawnFrom = null;
        for (int step = 0; step < STEPS && travelled < REACH; step++) {
            Vec3 to = position.add(velocity);
            Vec3 hit = hit(level, player, position, to);
            Vec3 end = hit == null ? to : hit;
            double length = end.distanceTo(position);
            if (travelled + length > START && length > 1.0E-6D) {
                Vec3 from = drawnFrom != null ? drawnFrom
                        : position.add(end.subtract(position).scale((START - travelled) / length));
                double share = Math.min(1.0D, (travelled + length) / REACH);
                int alpha = (int) Math.round(NEAR_ALPHA + (FAR_ALPHA - NEAR_ALPHA) * share);
                lines.add(new double[]{from.x, from.y, from.z, end.x, end.y, end.z, (alpha << 24) | COLOR, WIDTH});
                drawnFrom = end;
            }
            if (hit != null) {
                return;
            }
            travelled += length;
            position = to;
            velocity = velocity.scale(drag).add(0.0D, -gravity, 0.0D);
        }
    }

    private static Vec3 hit(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
        BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                player));
        Vec3 found = block.getType() == HitResult.Type.MISS ? null : block.getLocation();
        double best = found == null ? Double.POSITIVE_INFINITY : found.distanceToSqr(from);
        AABB area = new AABB(from, to).inflate(1.0D);
        for (Entity entity : level.getEntities(player, area, (Entity near) -> near.isPickable() && !near.isSpectator())) {
            Optional<Vec3> crossing = entity.getBoundingBox().inflate(0.3D).clip(from, to);
            if (crossing.isPresent() && crossing.get().distanceToSqr(from) < best) {
                best = crossing.get().distanceToSqr(from);
                found = crossing.get();
            }
        }
        return found;
    }
}
