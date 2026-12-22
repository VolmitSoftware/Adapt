package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An empty bucket picking up a fluid or powder snow. Cancelled: nothing is picked up. pickupBlock takes a
 * LivingEntity from 26.1, a Player in 1.21 and no entity in 1.20; one handler applies per version.
 */
@Mixin(BucketItem.class)
public abstract class BucketFillEvents {
    @WrapOperation(method = "use", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/BucketPickup;pickupBlock(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack adapt$filling(BucketPickup pickup, LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state,
                                   Operation<ItemStack> original, @Local(argsOnly = true) Player player) {
        return PlayerHooks.bucketFilling(player, pos, state) ? ItemStack.EMPTY : original.call(pickup, entity, level, pos, state);
    }

    @WrapOperation(method = "use", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/BucketPickup;pickupBlock(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack adapt$fillingPlayer(BucketPickup pickup, Player entity, LevelAccessor level, BlockPos pos, BlockState state,
                                         Operation<ItemStack> original) {
        return PlayerHooks.bucketFilling(entity, pos, state) ? ItemStack.EMPTY : original.call(pickup, entity, level, pos, state);
    }

    @WrapOperation(method = "use", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/BucketPickup;pickupBlock(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack adapt$fillingLevel(BucketPickup pickup, LevelAccessor level, BlockPos pos, BlockState state,
                                        Operation<ItemStack> original, @Local(argsOnly = true) Player player) {
        return PlayerHooks.bucketFilling(player, pos, state) ? ItemStack.EMPTY : original.call(pickup, level, pos, state);
    }
}
