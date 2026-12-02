package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.FoodGrants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Items granted as food for one player: using one starts eating, finishing it feeds them, and it eats on screen. */
@Mixin(Item.class)
public abstract class FoodUseEvents {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void adapt$eatGranted(Level level, Player player, InteractionHand hand,
                                  CallbackInfoReturnable<InteractionResultHolder<ItemStack>> callback) {
        ItemStack held = player.getItemInHand(hand);
        if (FoodGrants.edible(player, held)) {
            player.startUsingItem(hand);
            callback.setReturnValue(InteractionResultHolder.consume(held));
        }
    }

    @Inject(method = "finishUsingItem", at = @At("HEAD"), cancellable = true)
    private void adapt$finishGranted(ItemStack stack, Level level, LivingEntity entity,
                                     CallbackInfoReturnable<ItemStack> callback) {
        if (entity instanceof Player player) {
            FoodGrants.Grant grant = FoodGrants.find(player, stack);
            if (grant != null) {
                callback.setReturnValue(FoodGrants.eat(level, player, stack, grant));
            }
        }
    }

    @Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
    private void adapt$eatingAnimation(ItemStack stack, CallbackInfoReturnable<UseAnim> callback) {
        if (FoodGrants.eating(stack)) {
            callback.setReturnValue(UseAnim.EAT);
        }
    }
}
