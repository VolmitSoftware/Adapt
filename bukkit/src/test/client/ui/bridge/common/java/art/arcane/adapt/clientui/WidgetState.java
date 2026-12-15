package art.arcane.adapt.clientui;

import art.arcane.adapt.clientui.mixin.ContainerScreenAccessor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.world.inventory.Slot;

final class WidgetState {
    private WidgetState() {}

    static Slot hoveredSlot(ContainerScreenAccessor accessor) {
        return accessor.adaptUiHoveredSlot();
    }

    static boolean visible(AbstractWidget widget) {
        return widget.visible;
    }
}
