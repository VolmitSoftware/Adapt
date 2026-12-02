package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.projectile.EntityFlightBody;
import art.arcane.adapt.mod.fidelity.projectile.FlightBodies;
import art.arcane.adapt.mod.fidelity.projectile.FlightBody;
import art.arcane.adapt.mod.fidelity.projectile.FlightMath;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A styled projectile with a trail; it rests where it stopped for a moment, then goes. */
public class AdaptBolt extends AdaptEntity {
    static final int REST_TICKS = 40;
    /** Ticks of flown path a client keeps for the streak behind a homing bolt. */
    public static final int PATH_TICKS = 8;
    /** Share of the gap to the server position a client closes each tick. */
    static final double CORRECTION = 0.35D;
    /** Share of the server velocity a client blends in each tick. */
    static final double VELOCITY_CORRECTION = 0.25D;
    /** A gap this wide, or two and a half ticks of flight if wider, is a teleport the client did not see: it snaps. */
    static final double SNAP_DISTANCE = 3.0D;

    private boolean live;
    private int restTicks = -1;
    private @Nullable Id trail;
    private @Nullable Vec3 flown;
    private @Nullable Vec3 flownBefore;
    private Vec3 flownVelocity = Vec3.ZERO;
    private @Nullable Vec3 lastServer;
    private final Vec3[] path = new Vec3[PATH_TICKS];
    private int pathHead;
    private int pathSize;

    public AdaptBolt(EntityType<? extends AdaptBolt> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    /** Lets the bolt port spawn bolts. */
    public static void install() {
        FlightBodies.install(AdaptBolt::spawn);
    }

    private static Optional<FlightBody> spawn(Loc at, Id style, @Nullable Id trail) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptBolt bolt = new AdaptBolt(AdaptEntityTypes.BOLT, level);
        bolt.setPos(at.x(), at.y(), at.z());
        bolt.style(style);
        bolt.trail = trail;
        bolt.live = true;
        if (!level.addFreshEntity(bolt)) {
            return Optional.empty();
        }
        return Optional.of(new EntityFlightBody(bolt, (Vec3 point, Boolean place) -> bolt.restTicks = REST_TICKS));
    }

    @Override
    public EntityKind kind() {
        return EntityKind.BOLT;
    }

    /** The trail particle, or null. */
    public @Nullable Id trail() {
        return trail;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel)) {
            fly();
            return;
        }
        if (!live || restTicks == 0) {
            discard();
        } else if (restTicks > 0) {
            restTicks--;
        }
    }

    /**
     * Client side: flies the bolt itself with the same homing turn as the server, eased toward each server position, so
     * the drawn path curves every frame instead of stepping between position packets.
     */
    private void fly() {
        Vec3 server = new Vec3(getX(), getY(), getZ());
        Vec3 serverVelocity = ModRefs.vec(getDeltaMovement());
        Vec3 current = flown;
        boolean fresh = lastServer == null || lastServer.distanceSquared(server) > 1.0E-8D;
        lastServer = server;
        double snap = Math.max(SNAP_DISTANCE, flownVelocity.length() * 2.5D);
        if (current == null || current.distanceSquared(server) > snap * snap
                || serverVelocity.lengthSquared() < 1.0E-6D) {
            flown = server;
            flownBefore = server;
            flownVelocity = serverVelocity;
            record(server);
            return;
        }
        flownBefore = current;
        Vec3 eased = fresh ? current.add(server.subtract(current).multiply(CORRECTION)) : current;
        Vec3 velocity = fresh
                ? flownVelocity.add(serverVelocity.subtract(flownVelocity).multiply(VELOCITY_CORRECTION))
                : flownVelocity;
        Entity target = link() >= 0 && linkRate() > 0.0F ? level().getEntity(link()) : null;
        if (target != null && target.isAlive()) {
            Vec3 middle = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ());
            velocity = FlightMath.home(velocity, middle.subtract(eased), linkRate());
        }
        flownVelocity = velocity;
        flown = eased.add(velocity);
        record(flown);
    }

    private void record(Vec3 point) {
        pathHead = (pathHead + 1) % path.length;
        path[pathHead] = point;
        pathSize = Math.min(pathSize + 1, path.length);
    }

    /** Where the client draws the bolt between ticks; the entity position before the first client tick. */
    public Vec3 flownAt(float partialTick) {
        Vec3 to = flown;
        Vec3 from = flownBefore;
        if (to == null || from == null) {
            return new Vec3(getX(), getY(), getZ());
        }
        return from.add(to.subtract(from).multiply(partialTick));
    }

    /** The client's flown positions of past ticks, newest first, without the tick being drawn toward. */
    public List<Vec3> flownPath() {
        List<Vec3> out = new ArrayList<>(pathSize);
        for (int index = 1; index < pathSize; index++) {
            out.add(path[Math.floorMod(pathHead - index, path.length)]);
        }
        return out;
    }
}
