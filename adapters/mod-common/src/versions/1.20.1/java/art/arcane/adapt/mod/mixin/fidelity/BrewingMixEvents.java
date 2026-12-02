package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.registry.ModBrewing;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds the brewing mixes of declared potions to the mix table the first time a stand asks it, after registration. */
@Mixin(PotionBrewing.class)
public abstract class BrewingMixEvents {
    @Inject(method = "isIngredient", at = @At("HEAD"))
    private static void adapt$ingredient(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        ModBrewing.ensure();
    }

    @Inject(method = "hasMix", at = @At("HEAD"))
    private static void adapt$hasMix(ItemStack input, ItemStack ingredient, CallbackInfoReturnable<Boolean> callback) {
        ModBrewing.ensure();
    }

    @Inject(method = "mix", at = @At("HEAD"))
    private static void adapt$mix(ItemStack ingredient, ItemStack input, CallbackInfoReturnable<ItemStack> callback) {
        ModBrewing.ensure();
    }
}
