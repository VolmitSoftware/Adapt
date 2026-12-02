package art.arcane.adapt.client.world;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerPath;
import art.arcane.adapt.mod.fidelity.projectile.BoltPath;
import art.arcane.adapt.mod.fidelity.projectile.Collider;
import art.arcane.adapt.mod.fidelity.projectile.Contact;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The local player's aim arc: a thin faint white line along the predicted flight, traced every frame from the current
 * eye, look and bow draw, fading toward its end. It follows what the shot will do: Ricochet Bolt bounces off blocks,
 * Piercing passes through creatures, and a Heartseeker lock curves to its mark and on through each chained pass, all
 * stepped with the flight code the shot itself uses. Small rings mark bounces and strikes; a larger one the impact. A
 * cue keeps it shown.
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
    static final double MARK_RADIUS = 0.16D;
    static final int RING_ALPHA = 140;
    static final int MARK_ALPHA = 90;
    static final double SEEK_REACH = 160.0D;
    static final double MARK_SCAN = 48.0D;
    static final double HIT_MARGIN = 0.3D;
    static final Id STYLE = Id.adapt("ricochet_bolt");

    private static volatile double speed;
    private static volatile double drag;
    private static volatile double gravity;
    private static volatile long shownUntil;
    private static volatile boolean drawScaled;
    private static volatile boolean impact;
    private static volatile FxArgs shot = FxArgs.EMPTY;

    private AimArc() {
    }

    /**
     * Keeps the arc drawn for a moment longer with this flight; called each tick by the aim cue. With
     * {@code scaleByDraw} a bow being drawn scales the launch speed by its draw; {@code ring} marks the impact.
     */
    public static void show(double launchSpeed, double dragFactor, double gravityStep, boolean scaleByDraw,
                            boolean ring) {
        show(launchSpeed, dragFactor, gravityStep, scaleByDraw, ring, FxArgs.EMPTY);
    }

    /** As {@link #show(double, double, double, boolean, boolean)}, with the shot's bounces, passes and lock. */
    public static void show(double launchSpeed, double dragFactor, double gravityStep, boolean scaleByDraw,
                            boolean ring, FxArgs shotArgs) {
        speed = launchSpeed;
        drag = dragFactor;
        gravity = gravityStep;
        drawScaled = scaleByDraw;
        impact = ring;
        shot = shotArgs == null ? FxArgs.EMPTY : shotArgs;
        shownUntil = System.nanoTime() + HOLD_NANOS;
    }

    /** Whether a cue asked for the arc within the last moment. */
    public static boolean shown() {
        return System.nanoTime() <= shownUntil;
    }

    /** Vanilla's bow power for a draw of {@code ticks}: 0 to 1 over a second, eased. */
    static double bowPower(double ticks) {
        double drawn = ticks / 20.0D;
        return Math.min(1.0D, (drawn * drawn + drawn * 2.0D) / 3.0D);
    }

    static void add(List<double[]> lines, float partialTick) {
        if (!shown()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        FxArgs args = shot;
        if (args.flag("drawn") && !drawingLauncher(player)) {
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
        UUID seek = args.entity("seek", null);
        if (seek != null && seeking(lines, level, player, position, velocity, launch, seek, args)) {
            return;
        }
        BoltSpec spec = BoltSpec.builder(STYLE)
                .gravity(gravity)
                .drag(1.0D - drag)
                .bounces(Math.max(0, args.integer("bounces", 0)))
                .pierce(Math.max(0, args.integer("pierce", 0)))
                .lifetimeTicks(STEPS * (1 + Math.max(0, args.integer("bounces", 0))))
                .build();
        BoltPath.Path path = BoltPath.trace(spec, platform(position), platform(velocity), collider(level, player),
                args.number("speed_up", 1.0D), spec.lifetimeTicks());
        double reach = REACH * (1 + spec.bounces());
        polyline(lines, path.points(), reach);
        for (BoltPath.Mark mark : path.marks()) {
            if (mark.kind() == BoltPath.Kind.STOP) {
                if (impact && mark.normal().lengthSquared() > 0.5D) {
                    ring(lines, vanilla(mark.at()), vanilla(mark.normal()), RING_RADIUS, RING_ALPHA);
                }
            } else {
                Vec3 normal = mark.normal().lengthSquared() > 0.5D ? vanilla(mark.normal()) : player.getViewVector(partialTick);
                ring(lines, vanilla(mark.at()), normal, MARK_RADIUS, MARK_ALPHA);
            }
        }
    }

    /** An arc the server raised for a draw drops the moment the bow or crossbow is lowered, before the server ends it. */
    private static boolean drawingLauncher(LocalPlayer player) {
        return player.isUsingItem() && (player.getUseItem().getItem() instanceof BowItem
                || player.getUseItem().getItem() instanceof CrossbowItem);
    }

    /** Draws a locked Heartseeker shot; false when the mark is out of sight and the plain arc should draw. */
    private static boolean seeking(List<double[]> lines, ClientLevel level, LocalPlayer player, Vec3 position,
                                   Vec3 velocity, double launch, UUID seek, FxArgs args) {
        List<HeartseekerPath.Mark> marks = new ArrayList<>();
        boolean seen = false;
        AABB area = player.getBoundingBox().inflate(MARK_SCAN);
        for (Entity entity : level.getEntities(player, area, (Entity near) -> near instanceof LivingEntity
                && !(near instanceof ArmorStand) && near.isAlive() && !near.isSpectator())) {
            AABB box = entity.getBoundingBox();
            marks.add(new HeartseekerPath.Mark(entity.getUUID(),
                    new Box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ), 20));
            seen |= entity.getUUID().equals(seek);
        }
        if (!seen) {
            return false;
        }
        HeartseekerPath.Path path = HeartseekerPath.predict(HeartseekerPath.Settings.read(args, launch),
                platform(position), platform(velocity), seek, marks);
        polyline(lines, path.points(), SEEK_REACH);
        Vec3 look = velocity.normalize();
        for (art.arcane.adapt.platform.value.Vec3 hit : path.hits()) {
            ring(lines, vanilla(hit), look, MARK_RADIUS, MARK_ALPHA);
        }
        return true;
    }

    /** The flown points as a line, starting {@link #START} out from the eye and fading out by {@code reach}. */
    private static void polyline(List<double[]> lines, List<art.arcane.adapt.platform.value.Vec3> points, double reach) {
        double travelled = 0.0D;
        for (int index = 1; index < points.size() && travelled < reach; index++) {
            Vec3 from = vanilla(points.get(index - 1));
            Vec3 to = vanilla(points.get(index));
            double length = to.distanceTo(from);
            if (length > 1.0E-6D && travelled + length > START) {
                Vec3 start = travelled >= START ? from : from.add(to.subtract(from).scale((START - travelled) / length));
                double share = Math.min(1.0D, (travelled + length) / reach);
                int alpha = (int) Math.round(NEAR_ALPHA + (FAR_ALPHA - NEAR_ALPHA) * share);
                lines.add(new double[]{start.x, start.y, start.z, to.x, to.y, to.z, (alpha << 24) | COLOR, WIDTH});
            }
            travelled += length;
        }
    }

    /** A ring lying across {@code normal}, lifted just off a block face. */
    private static void ring(List<double[]> lines, Vec3 hit, Vec3 normal, double radius, int alpha) {
        Vec3 axis = normal.lengthSqr() < 1.0E-9D ? new Vec3(0.0D, 1.0D, 0.0D) : normal.normalize();
        Vec3 center = hit.add(axis.scale(0.02D));
        Vec3 u = Math.abs(axis.y) > 0.5D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 v = axis.cross(u).normalize();
        u = v.cross(axis).normalize();
        for (int segment = 0; segment < RING_SEGMENTS; segment++) {
            double from = Math.PI * 2.0D * segment / RING_SEGMENTS;
            double to = Math.PI * 2.0D * (segment + 1) / RING_SEGMENTS;
            Vec3 a = center.add(u.scale(Math.cos(from) * radius)).add(v.scale(Math.sin(from) * radius));
            Vec3 b = center.add(u.scale(Math.cos(to) * radius)).add(v.scale(Math.sin(to) * radius));
            lines.add(new double[]{a.x, a.y, a.z, b.x, b.y, b.z, (alpha << 24) | COLOR, WIDTH});
        }
    }

    /** The client world as the bolt flight sweeps it: block faces, and creatures widened as arrows hit them. */
    private static Collider collider(ClientLevel level, LocalPlayer player) {
        return (art.arcane.adapt.platform.value.Vec3 from, art.arcane.adapt.platform.value.Vec3 to, boolean entities,
                Set<Integer> skip) -> {
            Vec3 start = vanilla(from);
            Vec3 end = vanilla(to);
            BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
            Contact found = null;
            double best = Double.POSITIVE_INFINITY;
            if (block.getType() != HitResult.Type.MISS) {
                Vec3 at = block.getLocation();
                found = Contact.block(platform(at), new art.arcane.adapt.platform.value.Vec3(
                        block.getDirection().getStepX(), block.getDirection().getStepY(), block.getDirection().getStepZ()),
                        new BlockPos(block.getBlockPos().getX(), block.getBlockPos().getY(), block.getBlockPos().getZ()));
                best = at.distanceToSqr(start);
            }
            if (!entities) {
                return found;
            }
            AABB area = new AABB(start, end).inflate(1.0D);
            for (Entity entity : level.getEntities(player, area, (Entity near) -> near.isPickable() && !near.isSpectator()
                    && !skip.contains(near.getId()))) {
                Optional<Vec3> crossing = entity.getBoundingBox().inflate(HIT_MARGIN).clip(start, end);
                if (crossing.isPresent() && crossing.get().distanceToSqr(start) < best) {
                    best = crossing.get().distanceToSqr(start);
                    found = Contact.entity(platform(crossing.get()), entity.getId());
                }
            }
            return found;
        };
    }

    private static art.arcane.adapt.platform.value.Vec3 platform(Vec3 value) {
        return new art.arcane.adapt.platform.value.Vec3(value.x, value.y, value.z);
    }

    private static Vec3 vanilla(art.arcane.adapt.platform.value.Vec3 value) {
        return new Vec3(value.x(), value.y(), value.z());
    }
}
