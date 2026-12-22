package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A riptide trident launching its player; posted after the push so the velocity is the launch. */
@Mixin(Player.class)
public abstract class RiptideEvents {
    @Inject(method = "startAutoSpinAttack", at = @At("TAIL"))
    private void adapt$launched(int ticks, float damage, ItemStack trident, CallbackInfo callback) {
        PlayerHooks.riptide((Player) (Object) this, trident);
    }
}
