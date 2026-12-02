package art.arcane.adapt.mod.mixin.fidelity.client;

import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Opens vanilla's item model predicate registry, so Adapt's shields get the {@code blocking} predicate too. */
@Mixin(ItemProperties.class)
public interface ItemPropertiesInvoker {
    @Invoker("register")
    static void adapt$register(Item item, ResourceLocation name, ClampedItemPropertyFunction property) {
        throw new AssertionError();
    }
}
