package art.arcane.adapt.client.layer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** A worn skull whose stack names its own item model draws that model on the head instead of the skull. */
public final class HeadMask {
    private HeadMask() {
    }

    /** Runs after the renderer extracted the entity's head item into {@code state}. */
    public static void extract(LivingEntity entity, LivingEntityRenderState state) {
        if (state.wornHeadType == null) {
            return;
        }
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        Identifier model = head.get(DataComponents.ITEM_MODEL);
        if (model == null || Objects.equals(model, head.getPrototype().get(DataComponents.ITEM_MODEL))) {
            return;
        }
        state.wornHeadType = null;
        state.wornHeadProfile = null;
        Minecraft.getInstance().getItemModelResolver().updateForLiving(state.headItem, head, ItemDisplayContext.HEAD,
                entity);
    }
}
