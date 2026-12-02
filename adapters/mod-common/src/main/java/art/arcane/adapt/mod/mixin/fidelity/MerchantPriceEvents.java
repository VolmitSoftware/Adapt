package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModMerchantPort;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs merchant price hooks once vanilla has set the trading player's special prices. */
@Mixin(Villager.class)
public abstract class MerchantPriceEvents {
    @Inject(method = "updateSpecialPrices", at = @At("TAIL"))
    private void adapt$prices(Player player, CallbackInfo callback) {
        Villager villager = (Villager) (Object) this;
        ModMerchantPort.priced(villager, player, villager.getOffers());
    }
}
