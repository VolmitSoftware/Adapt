package art.arcane.adapt.clientui.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Accessor("leftPos")
    int adaptUiLeftPos();

    @Accessor("topPos")
    int adaptUiTopPos();

    @Invoker("getHoveredSlot")
    SlotWidget adaptUiHoveredWidget();
}
