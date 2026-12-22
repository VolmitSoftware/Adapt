package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.LootHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The items a container fill rolled, handed to LootHooks before they are spread into the container. */
@Mixin(LootTable.class)
public abstract class LootFillEvents {
    @WrapOperation(method = "fill", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> adapt$rolled(LootTable table, LootContext context, Operation<ObjectArrayList<ItemStack>> original) {
        ObjectArrayList<ItemStack> items = original.call(table, context);
        LootHooks.rolled(items);
        return items;
    }
}
