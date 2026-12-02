package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.items.ComponentTooltips;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Adds declared item component lines under an item's name. */
@Mixin(ItemStack.class)
public abstract class ComponentTooltipEvents {
    @Inject(method = "getTooltipLines", at = @At("RETURN"), cancellable = true, require = 0)
    private void adapt$componentLines(CallbackInfoReturnable<List<Component>> callback) {
        List<Component> lines = callback.getReturnValue();
        List<Component> merged = ComponentTooltips.append((ItemStack) (Object) this, lines);
        if (merged != lines) {
            callback.setReturnValue(merged);
        }
    }
}
