package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A riptide trident launching its player; posted after the push so the velocity is the launch. 1.20 does not
 * pass the trident, which is still the item in use while it is released.
 */
@Mixin(Player.class)
public abstract class RiptideEvents {
    @Inject(method = "startAutoSpinAttack", at = @At("TAIL"))
    private void adapt$launched(int ticks, CallbackInfo callback) {
        Player player = (Player) (Object) this;
        PlayerHooks.riptide(player, player.getUseItem());
    }
}
