package art.arcane.adapt.client.world;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The local player's aim arc: a thin faint white line along the predicted flight, traced every frame from the current
 * eye, look and bow draw, fading toward its end and stopping at the first block or creature it meets. A small ring
 * lying on the struck block face marks the impact. A cue keeps it shown.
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
    static final int RING_SEGMENTS = 12;
    static final double RING_RADIUS = 0.3D;
    static final int RING_ALPHA = 140;

    private static volatile double speed;
    private static volatile double drag;
    private static volatile double gravity;
    private static volatile long shownUntil;
    private static volatile boolean drawScaled;
    private static volatile boolean impact;

    private AimArc() {
    }

    /**
     * Keeps the arc drawn for a moment longer with this flight; called each tick by the aim cue. With
     * {@code scaleByDraw} a bow being drawn scales the launch speed by its draw; {@code ring} marks the impact.
     */
    public static void show(double launchSpeed, double dragFactor, double gravityStep, boolean scaleByDraw,
                            boolean ring) {
        speed = launchSpeed;
        drag = dragFactor;
        gravity = gravityStep;
        drawScaled = scaleByDraw;
        impact = ring;
        shownUntil = System.nanoTime() + HOLD_NANOS;
    }

    /** Vanilla's bow power for a draw of {@code ticks}: 0 to 1 over a second, eased. */
    static double bowPower(double ticks) {
        double drawn = ticks / 20.0D;
        return Math.min(1.0D, (drawn * drawn + drawn * 2.0D) / 3.0D);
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
        double launch = speed;
        if (drawScaled && player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem) {
            launch *= bowPower(player.getTicksUsingItem() + partialTick);
        }
        if (launch <= 1.0E-3D) {
            return;
        }
        Vec3 velocity = player.getViewVector(partialTick).scale(launch);
        double travelled = 0.0D;
        Vec3 drawnFrom = null;
        for (int step = 0; step < STEPS && travelled < REACH; step++) {
            Vec3 to = position.add(velocity);
            Hit hit = hit(level, player, position, to);
            Vec3 end = hit == null ? to : hit.at();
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
                if (impact && hit.face() != null) {
                    ring(lines, hit.at(), hit.face());
                }
                return;
            }
            travelled += length;
            position = to;
            velocity = velocity.scale(drag).add(0.0D, -gravity, 0.0D);
        }
    }

    /** Where the flight stops; {@code face} is the struck block face's normal, null on a creature. */
    private record Hit(Vec3 at, Vec3 face) {
    }

    /** A ring lying on the struck face, lifted just off it. */
    private static void ring(List<double[]> lines, Vec3 hit, Vec3 normal) {
        Vec3 center = hit.add(normal.scale(0.02D));
        Vec3 u = Math.abs(normal.y) > 0.5D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 v = normal.cross(u).normalize();
        u = v.cross(normal).normalize();
        for (int segment = 0; segment < RING_SEGMENTS; segment++) {
            double from = Math.PI * 2.0D * segment / RING_SEGMENTS;
            double to = Math.PI * 2.0D * (segment + 1) / RING_SEGMENTS;
            Vec3 a = center.add(u.scale(Math.cos(from) * RING_RADIUS)).add(v.scale(Math.sin(from) * RING_RADIUS));
            Vec3 b = center.add(u.scale(Math.cos(to) * RING_RADIUS)).add(v.scale(Math.sin(to) * RING_RADIUS));
            lines.add(new double[]{a.x, a.y, a.z, b.x, b.y, b.z, (RING_ALPHA << 24) | COLOR, WIDTH});
        }
    }

    private static Hit hit(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
        BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                player));
        Hit found = block.getType() == HitResult.Type.MISS ? null : new Hit(block.getLocation(),
                new Vec3(block.getDirection().getStepX(), block.getDirection().getStepY(), block.getDirection().getStepZ()));
        double best = found == null ? Double.POSITIVE_INFINITY : found.at().distanceToSqr(from);
        AABB area = new AABB(from, to).inflate(1.0D);
        for (Entity entity : level.getEntities(player, area, (Entity near) -> near.isPickable() && !near.isSpectator())) {
            Optional<Vec3> crossing = entity.getBoundingBox().inflate(0.3D).clip(from, to);
            if (crossing.isPresent() && crossing.get().distanceToSqr(from) < best) {
                best = crossing.get().distanceToSqr(from);
                found = new Hit(crossing.get(), null);
            }
        }
        return found;
    }
}
