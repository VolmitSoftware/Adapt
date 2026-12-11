package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.SurfaceSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The collision hook behind player surfaces, the same on the server and on the player's own client. */
public final class SurfaceCollision {
    private SurfaceCollision() {
    }

    public static boolean idle() {
        return SurfaceTable.SERVER.isEmpty() && SurfaceTable.CLIENT.isEmpty() && PhaseTable.SERVER.isEmpty()
            && PhaseTable.CLIENT.isEmpty();
    }

    /** The shape to use instead of {@code original}, or null to keep it. */
    public static VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                   VoxelShape original) {
        if (!(context instanceof EntityCollisionContext entityContext)) {
            return null;
        }
        Entity entity = entityContext.getEntity();
        if (entity == null) {
            return null;
        }
        boolean client = entity.level().isClientSide();
        if (!original.isEmpty()) {
            PhaseTable phases = client ? PhaseTable.CLIENT : PhaseTable.SERVER;
            if (phases.isEmpty() || !phases.phasing(entity.getUUID())) {
                return null;
            }
            return !context.isAbove(Shapes.block(), pos, false)
                || PhaseTable.sinksThrough(pos.getY() + original.max(Direction.Axis.Y), phases.floor(entity.getUUID()))
                ? Shapes.empty() : null;
        }
        SurfaceTable table = client ? SurfaceTable.CLIENT : SurfaceTable.SERVER;
        if (table.isEmpty() || (table == SurfaceTable.CLIENT && !table.bound(entity.level()))) {
            return null;
        }
        if (client && !(entity instanceof Player)) {
            return null;
        }
        SurfaceSpec.Medium medium = medium(state, level, pos);
        boolean solid = table.cellSolid(entity.getUUID(), pos.getX(), pos.getY(), pos.getZ())
            || (medium != null && table.fluidSolid(entity.getUUID(), medium, pos.getX(), pos.getY(), pos.getZ(),
            entity.getX(), entity.getZ(), context.isDescending()));
        if (!solid) {
            return null;
        }
        VoxelShape block = Shapes.block();
        return context.isAbove(block, pos, true) ? block : null;
    }

    /** The medium whose top is at this cell: the highest fluid block of a column, or powder snow. */
    static SurfaceSpec.Medium medium(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.is(Blocks.POWDER_SNOW)) {
            return SurfaceSpec.Medium.POWDER_SNOW;
        }
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty()) {
            return null;
        }
        if (level.getFluidState(pos.above()).getType().isSame(fluid.getType())) {
            return null;
        }
        if (fluid.getType().isSame(Fluids.LAVA)) {
            return SurfaceSpec.Medium.LAVA;
        }
        return fluid.getType().isSame(Fluids.WATER) ? SurfaceSpec.Medium.WATER : null;
    }
}
