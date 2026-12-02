package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.FoodGrants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives a granted food its eating time when a player starts using it, and ends its eating animation after. */
@Mixin(LivingEntity.class)
public abstract class FoodUseTimeEvents {
    @Shadow
    protected ItemStack useItem;

    @Shadow
    protected int useItemRemaining;

    @Unique
    private boolean adapt$wasUsing;

    @Shadow
    public abstract boolean isUsingItem();

    @Inject(method = "startUsingItem", at = @At("HEAD"))
    private void adapt$beforeUse(InteractionHand hand, CallbackInfo callback) {
        adapt$wasUsing = isUsingItem();
    }

    @Inject(method = "startUsingItem", at = @At("RETURN"))
    private void adapt$grantedUseTime(InteractionHand hand, CallbackInfo callback) {
        if (adapt$wasUsing || !((Object) this instanceof Player player) || useItem.isEmpty()) {
            return;
        }
        FoodGrants.Grant grant = FoodGrants.find(player, useItem);
        if (grant != null) {
            useItemRemaining = grant.eatTicks();
            FoodGrants.startEating(player);
        }
    }

    @Inject(method = "stopUsingItem", at = @At("HEAD"))
    private void adapt$stopEating(CallbackInfo callback) {
        if ((Object) this instanceof Player player) {
            FoodGrants.stopEating(player);
        }
    }
}
