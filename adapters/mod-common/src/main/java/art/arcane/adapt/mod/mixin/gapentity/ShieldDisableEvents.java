package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** An axe putting a player's shield on cooldown. Cancelled: no cooldown and the shield stays raised. */
@Mixin(BlocksAttacks.class)
public abstract class ShieldDisableEvents {
    @Unique
    private static boolean adapt$kept;

    @WrapOperation(method = "disable", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/ItemStack;I)V"))
    private void adapt$disabling(ItemCooldowns cooldowns, ItemStack shield, int ticks, Operation<Void> original,
                                 @Local(argsOnly = true) LivingEntity entity) {
        int result = entity instanceof Player player ? PlayerHooks.shieldDisabling(player, shield, ticks) : ticks;
        adapt$kept = result <= 0;
        if (!adapt$kept) {
            original.call(cooldowns, shield, result);
        }
    }

    @WrapOperation(method = "disable", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;stopUsingItem()V"))
    private void adapt$lowering(LivingEntity entity, Operation<Void> original) {
        boolean kept = adapt$kept;
        adapt$kept = false;
        if (!kept) {
            original.call(entity);
        }
    }
}
