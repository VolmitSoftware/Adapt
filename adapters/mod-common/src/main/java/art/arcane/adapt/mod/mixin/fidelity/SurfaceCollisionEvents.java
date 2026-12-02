package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.SurfaceCollision;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A fluid top or an added cell that is solid for the one player holding the surface. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class SurfaceCollisionEvents {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At("RETURN"), cancellable = true)
    private void adapt$surface(BlockGetter level, BlockPos pos, CollisionContext context,
                               CallbackInfoReturnable<VoxelShape> callback) {
        if (SurfaceCollision.idle()) {
            return;
        }
        VoxelShape shape = SurfaceCollision.shape((BlockState) (Object) this, level, pos, context,
            callback.getReturnValue());
        if (shape != null) {
            callback.setReturnValue(shape);
        }
    }
}
