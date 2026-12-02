package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.registry.ModBrewing;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the brewing mixes of declared potions to each brewing table a server builds. */
@Mixin(PotionBrewing.class)
public abstract class BrewingMixEvents {
    @Inject(method = "addVanillaMixes", at = @At("TAIL"))
    private static void adapt$addMixes(PotionBrewing.Builder builder, CallbackInfo callback) {
        ModBrewing.register(builder);
    }
}
