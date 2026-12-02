package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

/** A flight body over an Adapt entity: block clips and creature sweeps in its level, and moves of the entity. */
public final class EntityFlightBody implements FlightBody {
    public static final double SWEEP_MARGIN = 0.3D;

    private final Entity entity;
    private final BiConsumer<Vec3, Boolean> lander;

    public EntityFlightBody(Entity entity, BiConsumer<Vec3, Boolean> lander) {
        this.entity = entity;
        this.lander = lander;
    }

    @Override
    public EntityRef entity() {
        return ModRefs.entity(entity);
    }

    @Override
    public Collider collider() {
        return new Collider() {
            @Override
            public @Nullable Contact sweep(Vec3 from, Vec3 to, boolean entities, Set<Integer> skip) {
                return EntityFlightBody.this.sweep(from, to, entities, skip);
            }

            @Override
            public boolean inWater(Vec3 at) {
                return entity.level().getFluidState(net.minecraft.core.BlockPos.containing(at.x(), at.y(), at.z()))
                        .is(FluidTags.WATER);
            }

            @Override
            public @Nullable BlockRef block(BlockPos at) {
                return entity.level() instanceof ServerLevel server ? ModRefs.block(server, ModRefs.pos(at)) : null;
            }
        };
    }

    @Override
    public @Nullable EntityRef entity(int entityId) {
        Entity found = entity.level().getEntity(entityId);
        return found == null ? null : ModRefs.entity(found);
    }

    @Override
    public void place(Vec3 position, Vec3 velocity, float spin) {
        entity.setPos(position.x(), position.y(), position.z());
        entity.setDeltaMovement(ModRefs.vec(velocity));
        if (entity instanceof AdaptEntity adapt && adapt.spin() != spin % 360.0F) {
            adapt.spin(spin);
        }
    }

    @Override
    public void land(Vec3 at, boolean place) {
        entity.setPos(at.x(), at.y(), at.z());
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        lander.accept(at, place);
    }

    @Override
    public void pin(EntityRef target, Vec3 at) {
        target.setVelocity(Vec3.ZERO);
        target.setFallDistance(0.0F);
        Entity pinned = ModRefs.entity(target);
        if (pinned == null || target instanceof PlayerRef || pinned instanceof ServerPlayer) {
            return;
        }
        double half = pinned.getBbWidth() * 0.5D;
        Vec3 back = entity.getDeltaMovement().lengthSqr() > 1.0E-6D
                ? ModRefs.vec(entity.getDeltaMovement().normalize()).multiply(half) : Vec3.ZERO;
        pinned.setPos(at.x() - back.x(), at.y() - pinned.getBbHeight() * 0.5D, at.z() - back.z());
    }

    @Override
    public void discard() {
        if (!entity.isRemoved()) {
            entity.discard();
        }
    }

    private @Nullable Contact sweep(Vec3 from, Vec3 to, boolean entities, Set<Integer> skip) {
        Level level = entity.level();
        net.minecraft.world.phys.Vec3 start = ModRefs.vec(from);
        net.minecraft.world.phys.Vec3 end = ModRefs.vec(to);
        Contact found = null;
        double best = Double.POSITIVE_INFINITY;
        BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                entity));
        if (block.getType() != HitResult.Type.MISS) {
            Direction face = block.getDirection();
            best = block.getLocation().distanceToSqr(start);
            found = Contact.block(ModRefs.vec(block.getLocation()),
                    new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()), ModRefs.pos(block.getBlockPos()));
        }
        if (!entities) {
            return found;
        }
        AABB area = new AABB(start, end).inflate(SWEEP_MARGIN + 1.0D);
        for (Entity candidate : level.getEntities(entity, area, (Entity near) -> near.isPickable() && !near.isSpectator()
                && near.isAlive() && !skip.contains(near.getId()))) {
            Optional<net.minecraft.world.phys.Vec3> hit = candidate.getBoundingBox().inflate(SWEEP_MARGIN).clip(start, end);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = hit.get().distanceToSqr(start);
            if (distance < best) {
                best = distance;
                found = Contact.entity(ModRefs.vec(hit.get()), candidate.getId());
            }
        }
        return found;
    }
}
