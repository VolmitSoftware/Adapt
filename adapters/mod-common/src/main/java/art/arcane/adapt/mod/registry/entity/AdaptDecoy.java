package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.event.CombatHooks;
import art.arcane.adapt.mod.fidelity.decoy.DecoyRuntime;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A stand-in drawn with its owner's model and skin. The server's decoy runtime drives it and it is never saved; the
 * owner id and whether it copies the owner's equipment are synced to clients.
 */
public class AdaptDecoy extends AdaptEntity {
    private static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(AdaptDecoy.class,
        EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(AdaptDecoy.class,
        EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TINT = SynchedEntityData.defineId(AdaptDecoy.class,
        EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DRESS = SynchedEntityData.defineId(AdaptDecoy.class,
        EntityDataSerializers.STRING);
    private static final double GRAVITY = 0.08D;
    private static final double JUMP = 0.42D;

    private int useTicks;
    private Vec3 walkTarget;
    private double walkSpeed;

    public AdaptDecoy(EntityType<? extends AdaptDecoy> type, Level level) {
        super(type, level);
    }

    @Override
    public EntityKind kind() {
        return EntityKind.DECOY;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, "");
        builder.define(LOOK, 0);
        builder.define(TINT, -1);
        builder.define(DRESS, "");
    }

    public final void owner(UUID owner, boolean mimicEquipment) {
        getEntityData().set(OWNER, DecoyOwner.encode(owner, mimicEquipment));
    }

    /** The owner whose model and skin this decoy shows; null before one is set. */
    public final UUID owner() {
        return DecoyOwner.owner(getEntityData().get(OWNER));
    }

    public final boolean mimicsEquipment() {
        return DecoyOwner.mimics(getEntityData().get(OWNER));
    }

    /** The vanilla pose and body tint clients draw; {@code tint} is packed RGB or -1. */
    public final void look(int pose, int tint) {
        getEntityData().set(LOOK, DecoyLook.withPose(getEntityData().get(LOOK), pose));
        getEntityData().set(TINT, tint);
    }

    public final int look() {
        return getEntityData().get(LOOK);
    }

    public final int tint() {
        return getEntityData().get(TINT);
    }

    /** Recolours the body; {@code tint} is packed RGB or -1. */
    public final void tint(int tint) {
        getEntityData().set(TINT, tint);
    }

    /** The coat and held items clients draw in place of the owner's. */
    public final DecoyDress dress() {
        return DecoyDress.decode(getEntityData().get(DRESS));
    }

    public final void dress(DecoyDress dress) {
        getEntityData().set(DRESS, dress == null ? "" : dress.encode());
    }

    /** Uses the item in hand 1 (main) or 2 (off) for {@code ticks}, then lets go. */
    public final void useItem(int hand, int ticks) {
        useTicks = Math.max(1, ticks);
        getEntityData().set(LOOK, DecoyLook.withUse(getEntityData().get(LOOK), hand));
    }

    public final void swing(int hand) {
        getEntityData().set(LOOK, DecoyLook.withSwing(getEntityData().get(LOOK), hand));
    }

    /** Walks toward a point at {@code speed} blocks per tick; null stands still. */
    public final void walkTo(Vec3 target, double speed) {
        this.walkTarget = target;
        this.walkSpeed = speed;
    }

    public final boolean walking() {
        return walkTarget != null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        if (!DecoyRuntime.INSTANCE.drives(this)) {
            discard();
            return;
        }
        if (useTicks > 0 && --useTicks == 0) {
            getEntityData().set(LOOK, DecoyLook.withUse(getEntityData().get(LOOK), 0));
        }
        if (DecoyLook.pose(getEntityData().get(LOOK)) == DecoyLook.CLINGING) {
            setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            return;
        }
        step();
    }

    private void step() {
        Vec3 motion = getDeltaMovement();
        double vx = 0.0D;
        double vz = 0.0D;
        if (walkTarget != null) {
            double dx = walkTarget.x - getX();
            double dz = walkTarget.z - getZ();
            double distance = Math.sqrt((dx * dx) + (dz * dz));
            if (distance < 0.3D) {
                walkTarget = null;
            } else {
                vx = dx / distance * walkSpeed;
                vz = dz / distance * walkSpeed;
                setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D));
            }
        }
        double vy = onGround() ? 0.0D : (motion.y - GRAVITY) * 0.98D;
        if (onGround() && horizontalCollision && walkTarget != null) {
            vy = JUMP;
        }
        setDeltaMovement(vx, vy, vz);
        move(MoverType.SELF, getDeltaMovement());
    }

    /** Posts the hit as damage to an entity first, so content can read, change or cancel it as on any target. */
    @Override
    protected boolean struck(DamageSource source, float amount) {
        float landed = level() instanceof ServerLevel server ? CombatHooks.damagingObject(this, server, source, amount)
            : amount;
        return landed >= 0.0F && DecoyRuntime.INSTANCE.struck(this, source.getEntity(), landed);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
