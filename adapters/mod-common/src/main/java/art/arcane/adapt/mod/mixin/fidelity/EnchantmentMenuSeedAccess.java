package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.EnchantmentMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The seed an open enchanting table rolls its offers from. */
@Mixin(EnchantmentMenu.class)
public interface EnchantmentMenuSeedAccess {
    @Accessor("enchantmentSeed")
    DataSlot adapt$enchantmentSeed();
}
