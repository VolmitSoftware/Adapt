package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.event.EntityHooks;
import art.arcane.adapt.mod.event.ExplosionYield;
import art.arcane.adapt.mod.event.block.IgniteHooks;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explosion block damage, after entities were hurt and before blocks break, with the block list and yield editable. */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionEvents implements ExplosionYield {
    @Unique
    private float adapt$yield = Float.NaN;

    @Override
    public float adapt$yield() {
        return adapt$yield;
    }

    @Override
    public void adapt$yield(float yield) {
        adapt$yield = yield;
    }

    /** Each ignition belongs to the direct explosive, including a warded ghast fireball. */
    @WrapOperation(method = "createFire", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$blastFire(ServerLevel world, BlockPos pos, BlockState state, Operation<Boolean> original) {
        ServerExplosion blast = (ServerExplosion) (Object) this;
        return !IgniteHooks.igniting(world, pos, BlockIgniteEvent.Cause.EXPLOSION, blast.getDirectSourceEntity())
            && original.call(world, pos, state);
    }

    @Inject(method = "interactWithBlocks", at = @At("HEAD"), cancellable = true)
    private void adapt$exploding(List<BlockPos> blocks, CallbackInfo callback) {
        if (EntityHooks.exploding((ServerExplosion) (Object) this, blocks)) {
            callback.cancel();
        }
    }
}
