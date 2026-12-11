package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.inventory.ContainerHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.InsertIntoContainerDispenseBehavior;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A dropper moving an item into the container it faces; dropping into the world is a dispense (DispenserBlockEvents). */
@Mixin(InsertIntoContainerDispenseBehavior.class)
public abstract class DropperBlockEvents {
    @WrapOperation(method = "execute", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack adapt$transferring(Container from, Container into, ItemStack stack, Direction direction, Operation<ItemStack> original) {
        if (!ContainerHooks.moving(from, into, stack, true)) {
            return stack;
        }
        return original.call(from, into, stack, direction);
    }
}
