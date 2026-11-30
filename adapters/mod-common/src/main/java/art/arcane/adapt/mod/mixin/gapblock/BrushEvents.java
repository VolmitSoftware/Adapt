package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.BrushHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A finished brush of a suspicious block; a cancel leaves the block and its find in place. */
@Mixin(BrushableBlockEntity.class)
public abstract class BrushEvents {
    @Inject(method = "brushingCompleted", at = @At("HEAD"), cancellable = true)
    private void adapt$brushed(ServerLevel level, LivingEntity user, ItemStack brush, CallbackInfo ci) {
        BrushableBlockEntity self = (BrushableBlockEntity) (Object) this;
        if (user instanceof ServerPlayer player && BrushHooks.brushed(player, level, self.getBlockPos(), self.getBlockState())) {
            ci.cancel();
        }
    }
}
