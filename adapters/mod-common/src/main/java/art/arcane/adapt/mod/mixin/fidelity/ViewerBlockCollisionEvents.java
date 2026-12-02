package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.viewer.ModViewerBlockPort;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Viewer-only blocks that are not solid for others have no collision for entities that cannot see them. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class ViewerBlockCollisionEvents {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
        + "Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At("HEAD"), cancellable = true)
    private void adapt$passThrough(BlockGetter level, BlockPos pos, CollisionContext context,
                                   CallbackInfoReturnable<VoxelShape> callback) {
        if (context instanceof EntityCollisionContext entityContext
            && ModViewerBlockPort.passes(level, pos, entityContext.getEntity())) {
            callback.setReturnValue(Shapes.empty());
        }
    }
}
