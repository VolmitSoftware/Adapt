package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Optional;

/**
 * The server's view of a player for kernel replays, in the world frame; for a mounted kernel the vehicle the player
 * rides.
 */
final class PlayerBody implements MotionBody {
    private static final Id BOW = Id.minecraft("bow");
    private static final double LEDGE_STEP = 0.0625D;
    private static final double[][] SIDES = {{1.0D, 0.0D}, {-1.0D, 0.0D}, {0.0D, 1.0D}, {0.0D, -1.0D}};

    private final PlayerRef player;
    private final EntityRef subject;
    private final WorldRef world;
    private final Loc location;
    private final Box box;

    PlayerBody(PlayerRef player) {
        this(player, player);
    }

    private PlayerBody(PlayerRef player, EntityRef subject) {
        this.player = player;
        this.subject = subject;
        this.world = subject.world();
        this.location = subject.location();
        this.box = subject.boundingBox();
    }

    /** The vehicle {@code player} rides as a mounted kernel's body, or null when they ride nothing. */
    static PlayerBody vehicle(PlayerRef player) {
        EntityRef vehicle = player.vehicle();
        return vehicle == null ? null : new PlayerBody(player, vehicle);
    }

    @Override
    public Vec3 position() {
        return new Vec3(location.x(), location.y(), location.z());
    }

    @Override
    public Vec3 velocity() {
        return subject == player ? player.movement() : subject.velocity();
    }

    @Override
    public boolean onGround() {
        return subject.isOnGround();
    }

    @Override
    public boolean sprinting() {
        return subject == player && player.isSprinting();
    }

    @Override
    public boolean drawingBow() {
        if (subject != player || !player.isHandRaised()) {
            return false;
        }
        ItemRef active = player.activeItem();
        return active != null && BOW.equals(active.type());
    }

    @Override
    public Fluid fluid() {
        return subject.isInLava() ? Fluid.LAVA : subject.isInWater() ? Fluid.WATER : Fluid.NONE;
    }

    @Override
    public Pose pose() {
        return subject == player ? player.pose() : Pose.STANDING;
    }

    @Override
    public double width() {
        return subject.width();
    }

    @Override
    public double height() {
        return subject.height();
    }

    @Override
    public boolean riding() {
        return subject != player || player.vehicle() != null;
    }

    @Override
    public Orientation orientation() {
        return GravityPort.current().of(player);
    }

    @Override
    public Optional<WallContact> wallContact(double reach) {
        WallContact nearest = null;
        for (double[] side : SIDES) {
            for (double gap = 0.0D; gap <= reach; gap += LEDGE_STEP) {
                if (collides(side[0] * gap, 0.0D, side[1] * gap)) {
                    if (nearest == null || gap < nearest.distance()) {
                        nearest = new WallContact(new Vec3(-side[0], 0.0D, -side[1]), gap);
                    }
                    break;
                }
            }
        }
        return Optional.ofNullable(nearest);
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
        return world.blockAt((int) Math.floor(location.x() + dx), (int) Math.floor(location.y() + dy),
            (int) Math.floor(location.z() + dz)).type();
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
        Box moved = box.shift(dx, dy, dz).expand(-1.0E-7D);
        int minX = (int) Math.floor(moved.minX());
        int maxX = (int) Math.floor(moved.maxX());
        int minY = (int) Math.floor(moved.minY());
        int maxY = (int) Math.floor(moved.maxY());
        int minZ = (int) Math.floor(moved.minZ());
        int maxZ = (int) Math.floor(moved.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockRef block = world.blockAt(x, y, z);
                    if (block.isPassable()) {
                        continue;
                    }
                    for (Box part : block.collisionBoxes()) {
                        if (part.overlaps(moved)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
        for (double drop = LEDGE_STEP; drop <= maxDrop; drop += LEDGE_STEP) {
            if (collides(0.0D, -drop, 0.0D)) {
                return drop - LEDGE_STEP;
            }
        }
        return -1.0D;
    }
}
