package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.BlockHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A dispenser or a dropper using an item; a cancel keeps the stack in its slot. A dropper facing a container moves the
 * item instead (DropperBlockEvents), so that move is not a dispense.
 */
@Mixin(DispenserBlock.class)
public abstract class DispenserBlockEvents {
    @WrapOperation(method = "dispenseFrom", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/dispenser/DispenseBehavior;dispense(Ljava/lang/Iterable;Lnet/minecraft/core/dispenser/BlockSource;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack adapt$dispensing(Iterable<DispenseBehavior> behaviors, BlockSource source, ItemStack stack, Operation<ItemStack> original) {
        Direction facing = source.state().getValue(DispenserBlock.FACING);
        boolean intoContainer = (Object) this instanceof DropperBlock
                && HopperBlockEntity.getContainerAt(source.level(), source.pos().relative(facing)) != null;
        if (!intoContainer && !BlockHooks.dispense(source.level(), source.pos(), stack, facing)) {
            return stack;
        }
        return original.call(behaviors, source, stack);
    }
}
