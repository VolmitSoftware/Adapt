package art.arcane.adapt.client.motion;

import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.mod.fidelity.motion.ClimbSlide;
import art.arcane.adapt.mod.fidelity.world.PhaseTable;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.block.Block;

import java.util.Optional;

/**
 * The local player as a kernel sees it, against the real collision box, in the world frame; for a mounted kernel the
 * vehicle the player steers.
 */
final class LocalPlayerBody implements MotionBody {
    private static final double STEP = 0.0625D;
    private static final double GRAVITY = 0.08D;
    private static final double[][] SIDES = {{1.0D, 0.0D}, {-1.0D, 0.0D}, {0.0D, 1.0D}, {0.0D, -1.0D}};

    private final Entity player;
    private final boolean mounted;

    LocalPlayerBody(LocalPlayer player) {
        this.player = player;
        this.mounted = false;
    }

    /** The vehicle a riding player steers, as a mounted kernel's body. */
    static LocalPlayerBody vehicle(Entity vehicle) {
        return new LocalPlayerBody(vehicle);
    }

    private LocalPlayerBody(Entity vehicle) {
        this.player = vehicle;
        this.mounted = true;
    }

    @Override
    public Vec3 position() {
        return new Vec3(player.getX(), player.getY(), player.getZ());
    }

    @Override
    public Vec3 velocity() {
        net.minecraft.world.phys.Vec3 motion = player.getDeltaMovement();
        return new Vec3(motion.x, motion.y, motion.z);
    }

    @Override
    public boolean onGround() {
        return player.onGround();
    }

    @Override
    public boolean sprinting() {
        return player.isSprinting();
    }

    @Override
    public boolean drawingBow() {
        return !mounted && player instanceof LivingEntity living && living.isUsingItem()
                && living.getUseItem().getItem() instanceof BowItem;
    }

    @Override
    public Fluid fluid() {
        return player.isInLava() ? Fluid.LAVA : player.isInWater() ? Fluid.WATER : Fluid.NONE;
    }

    @Override
    public Pose pose() {
        String name = player.getPose().name();
        if (name.equals("CROUCHING")) {
            return Pose.SNEAKING;
        }
        for (Pose pose : Pose.values()) {
            if (pose.name().equals(name)) {
                return pose;
            }
        }
        return Pose.STANDING;
    }

    @Override
    public double width() {
        return player.getBbWidth();
    }

    @Override
    public double height() {
        return player.getBbHeight();
    }

    @Override
    public boolean riding() {
        return mounted || player.isPassenger();
    }

    @Override
    public Orientation orientation() {
        return Orientation.WORLD;
    }

    @Override
    public Optional<WallContact> wallContact(double reach) {
        WallContact nearest = null;
        for (double[] side : SIDES) {
            for (double gap = 0.0D; gap <= reach; gap += STEP) {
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
        BlockPos at = new BlockPos((int) Math.floor(player.getX() + dx), (int) Math.floor(player.getY() + dy),
            (int) Math.floor(player.getZ() + dz));
        Block block = player.level().getBlockState(at).getBlock();
        return Id.parse(BuiltInRegistries.BLOCK.getKey(block).toString());
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
        return !player.level().noCollision(player, player.getBoundingBox().move(dx, dy, dz).deflate(1.0E-7D));
    }

    @Override
    public double ledgeBelow(double maxDrop) {
        for (double drop = STEP; drop <= maxDrop; drop += STEP) {
            if (collides(0.0D, -drop, 0.0D)) {
                return drop - STEP;
            }
        }
        return -1.0D;
    }

    /** Applies a kernel's tick at the end of the client tick, so the next tick's physics moves with it. */
    void apply(MotionResult result) {
        Vec3 offset = result.displacement();
        if (offset != null && offset.isFinite()) {
            player.setPos(player.getX() + offset.x(), player.getY() + offset.y(), player.getZ() + offset.z());
        }
        Float yaw = result.turnYaw();
        if (yaw != null && Float.isFinite(yaw)) {
            player.setYRot(yaw);
            player.yRotO = yaw;
            player.setYHeadRot(yaw);
            if (player instanceof LivingEntity living) {
                living.yHeadRotO = yaw;
                living.yBodyRot = yaw;
                living.yBodyRotO = yaw;
            }
        }
        if (result.noCollideTicks() > 0) {
            PhaseTable.CLIENT.open(player.getUUID(), result.noCollideTicks(), PhaseTable.sinkFloor(player.getY(), result));
        }
        Vec3 velocity = result.velocity();
        if (velocity != null) {
            player.setDeltaMovement(velocity.x(), velocity.y(), velocity.z());
        }
        if (result.climbFall() > 0.0D) {
            ClimbSlide.allow(player.getUUID(), result.climbFall());
        }
        if (result.gravityScale() != 1.0D) {
            net.minecraft.world.phys.Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, motion.y + fluidGravity() * (1.0D - result.gravityScale()), motion.z);
        }
        Pose pose = result.holdPose();
        if (pose == Pose.SWIMMING) {
            player.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        } else if (pose == Pose.SNEAKING) {
            player.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        }
    }

    /**
     * One tick of the gravity the body actually feels, which the lift added at the end of the tick cancels: lava pulls
     * a quarter of air gravity and water a sixteenth, so compensating either with the air value floats a swimmer up
     * and out of the fluid.
     */
    private double fluidGravity() {
        if (player.isInLava()) {
            return GRAVITY / 4.0D;
        }
        if (player.isInWater()) {
            return GRAVITY / 16.0D;
        }
        return GRAVITY;
    }

    static void push(LocalPlayer player, Vec3 velocity) {
        net.minecraft.world.phys.Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x + velocity.x(), motion.y + velocity.y(), motion.z + velocity.z());
    }

    static void snap(LocalPlayer player, Vec3 position, Vec3 velocity) {
        player.setPos(position.x(), position.y(), position.z());
        player.setDeltaMovement(velocity.x(), velocity.y(), velocity.z());
    }
}
