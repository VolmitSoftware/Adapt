package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.inventory.ContainerHooks;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The anvil result and cost, after vanilla (and the loader's anvil event) computed them. */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuEvents {
    @Shadow
    @Final
    private DataSlot cost;

    @Shadow
    private String itemName;

    /**
     * The third 40 in the result computation is the "Too Expensive!" check; the first two price stacked inputs and cap
     * renames. NeoForge 26 moves the computation into createResultInternal.
     */
    @ModifyConstant(method = {"createResult", "createResultInternal"}, constant = @Constant(intValue = 40, ordinal = 2))
    private int adapt$limit(int limit) {
        return ContainerHooks.anvilLimit((AbstractContainerMenu) (Object) this, limit);
    }

    @Inject(method = "createResult", at = @At("RETURN"))
    private void adapt$prepared(CallbackInfo callback) {
        ContainerHooks.preparedAnvil((AbstractContainerMenu) (Object) this, itemName, cost.get(), cost::set);
    }
}
