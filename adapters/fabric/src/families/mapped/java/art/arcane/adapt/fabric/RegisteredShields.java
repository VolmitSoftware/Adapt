package art.arcane.adapt.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;

/** The shields Adapt registers; other mods' shields keep whatever their own code does. */
public final class RegisteredShields {
    private RegisteredShields() {
    }

    public static boolean adapt(ItemStack stack) {
        return stack.getItem() instanceof ShieldItem && "adapt".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }
}
