package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An axe putting a player's shield on cooldown; Player.disableShield takes a chance flag in 1.20 and nothing
 * in 1.21. Cancelled: no cooldown and the shield stays raised.
 */
@Mixin(Player.class)
public abstract class ShieldDisableEvents {
    @Unique
    private boolean adapt$kept;

    @WrapOperation(method = "disableShield", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void adapt$disabling(ItemCooldowns cooldowns, Item shield, int ticks, Operation<Void> original) {
        Player player = (Player) (Object) this;
        int result = PlayerHooks.shieldDisabling(player, player.getUseItem(), ticks);
        adapt$kept = result <= 0;
        if (!adapt$kept) {
            original.call(cooldowns, shield, result);
        }
    }

    @WrapOperation(method = "disableShield", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Player;stopUsingItem()V"))
    private void adapt$lowering(Player player, Operation<Void> original) {
        boolean kept = adapt$kept;
        adapt$kept = false;
        if (!kept) {
            original.call(player);
        }
    }
}
